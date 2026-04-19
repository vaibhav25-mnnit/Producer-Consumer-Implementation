// Buffer.java - Common interface for all implementations
public interface Buffer {
    void produce(int item) throws InterruptedException;
    int consume() throws InterruptedException;
}