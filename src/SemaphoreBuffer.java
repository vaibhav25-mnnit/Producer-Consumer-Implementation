// SemaphoreBuffer.java
import java.util.concurrent.Semaphore;

public class SemaphoreBuffer implements Buffer {
    private final int[] slots = new int[5];
    private int idx = 0;

    private final Semaphore emptySlots  = new Semaphore(5); // producer can produce 5 times before blocking
    private final Semaphore filledSlots = new Semaphore(0); // consumer blocks until producer fills one
    private final Semaphore mutex       = new Semaphore(1); // binary semaphore for mutual exclusion

    @Override
    public void produce(int item) throws InterruptedException {
        emptySlots.acquire();  // wait for an empty slot (any thread can release this)
        mutex.acquire();       // exclusive access to buffer

        slots[idx++] = item;
        System.out.println("[Semaphore] Produced: " + item + " | idx: " + idx);

        mutex.release();       // release exclusive access
        filledSlots.release(); // signal consumer that one more item is available
    }

    @Override
    public int consume() throws InterruptedException {
        filledSlots.acquire(); // wait for a filled slot
        mutex.acquire();       // exclusive access to buffer

        int item = slots[--idx];
        System.out.println("[Semaphore] Consumed: " + item + " | idx: " + idx);

        mutex.release();       // release exclusive access
        emptySlots.release();  // signal producer that one more slot is free
        return item;
    }
}