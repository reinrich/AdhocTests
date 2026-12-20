import javax.management.MBeanServer;
import javax.management.ObjectName;
import java.lang.management.ManagementFactory;

public class TestPreemptMonitorEnterC2Stub {

    static final Object LOCK = new Object();
    static long counter;

    /**
     * Test:
     * - get c2 compiled (warmup)
     * - virtual thread vt calls while other thread holds lock
     * - vt goes slowpath to runtime using c2 runtime stub
     * - vt gets preempted on blocking monitor enter
     */
    static void dontinline_testMethod(Object lock) {
        synchronized (lock) {
            ++counter;
        }
    }

    public static void main(String[] args) throws Exception {
        warmup();

        // -Xlog:continuations*=trace::u,tid,tg
        dontinline_activateLogging(0);

        Thread vt;
        synchronized (LOCK) {
            vt = Thread.ofVirtual().name("vt").start(() -> dontinline_testMethod(LOCK));

            // Wait until vt is blocked on LOCK.
            while (vt.getState() != Thread.State.BLOCKED) {
                if (!vt.isAlive()) {
                    throw new RuntimeException("vt terminated without blocking");
                }
                Thread.onSpinWait();
            }
        } // release LOCK -> vt is resumed and thawed

        vt.join();
    }

    static void warmup() throws Exception {
        Thread t = Thread.ofVirtual().start(() -> {
            for (int i = 0; i < 50_000; i++) {
                dontinline_testMethod(LOCK);
            }
        });
        t.join();
    }

    public static void dontinline_activateLogging(int remainingIters) {
        try {
            MBeanServer mbs = ManagementFactory.getPlatformMBeanServer();
            ObjectName oname = new ObjectName("com.sun.management:type=DiagnosticCommand");
            String operationName = "vmLog";
            String[] params = new String[] { "what=continuations=trace", "decorators=u,tid,tg" };
            String[] signature = new String[] { String[].class.getName() };
            String result = (String) mbs.invoke(oname, operationName, new Object[] { params }, signature);
            System.out.println("JVM Unified Logging update result:\n" + result);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public static void log(String msg) {
        System.out.println(msg);
        System.err.println(msg);
    }
}
