// ReentrantLockBuffer.java
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;

public class ReentrantLockBuffer implements Buffer {
    private final int[] slots = new int[5];
    private int idx = 0;

    private final ReentrantLock lock = new ReentrantLock();
    private final Condition notFull  = lock.newCondition(); // producers wait here
    private final Condition notEmpty = lock.newCondition(); // consumers wait here

    @Override
    public void produce(int item) throws InterruptedException {
        lock.lock();
        try {
            while (idx >= 5) {
                System.out.println("[ReentrantLock] Buffer full, producer waiting...");
                notFull.await(); // only producers sleep here
            }
            slots[idx++] = item;
            System.out.println("[ReentrantLock] Produced: " + item + " | idx: " + idx);
            notEmpty.signal(); // wake up only consumers
        } finally {
            lock.unlock(); // always in finally to avoid deadlock
        }
    }

    @Override
    public int consume() throws InterruptedException {
        lock.lock();
        try {
            while (idx <= 0) {
                System.out.println("[ReentrantLock] Buffer empty, consumer waiting...");
                notEmpty.await(); // only consumers sleep here
            }
            int item = slots[--idx];
            System.out.println("[ReentrantLock] Consumed: " + item + " | idx: " + idx);
            notFull.signal(); // wake up only producers
            return item;
        } finally {
            lock.unlock();
        }
    }
}