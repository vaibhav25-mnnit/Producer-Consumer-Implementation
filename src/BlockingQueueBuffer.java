// BlockingQueueBuffer.java
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

public class BlockingQueueBuffer implements Buffer {
    // ArrayBlockingQueue handles all locking and blocking internally
    private final BlockingQueue<Integer> queue = new ArrayBlockingQueue<>(5);

    @Override
    public void produce(int item) throws InterruptedException {
        queue.put(item); // blocks automatically if full
        System.out.println("[BlockingQueue] Produced: " + item + " | size: " + queue.size());
    }

    @Override
    public int consume() throws InterruptedException {
        int item = queue.take(); // blocks automatically if empty
        System.out.println("[BlockingQueue] Consumed: " + item + " | size: " + queue.size());
        return item;
    }
}