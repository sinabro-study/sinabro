import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.LongAdder

fun main() {
    val controller = OverloadController(
        workers = 2,
        queueCapacity = 3
    )

    val threadCount = 100
    val executor = Executors.newFixedThreadPool(threadCount)

    val readyLatch = CountDownLatch(threadCount)
    val startLatch = CountDownLatch(1)
    val doneLatch = CountDownLatch(threadCount)
    val workLatch = CountDownLatch(1)

    val futures = ConcurrentLinkedQueue<CompletableFuture<Unit>>()

    try {
        repeat(threadCount) {
            executor.submit {
                readyLatch.countDown()

                try {
                    startLatch.await()
                    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
                    val future = controller.submit(deadline) {
                        workLatch.await()
                    }

                    futures += future
                } finally {
                    doneLatch.countDown()
                }
            }
        }

        check(readyLatch.await(5, TimeUnit.SECONDS))
        startLatch.countDown()
        check(doneLatch.await(5, TimeUnit.SECONDS))

        check(futures.size == 100)
        check(controller.admitted.sum() == 5L)
        check(controller.rejected.sum() == 95L)
        check(controller.completed.sum() == 0L)
        check(controller.queueSize() == 3)

        workLatch.countDown()

        var rejectedCount = 0

        futures.forEach { future ->
            try {
                future.get(5, TimeUnit.SECONDS)
            } catch (e: ExecutionException) {
                check(e.cause is RejectedExecutionException)
                rejectedCount++
            }
        }

        check(rejectedCount == 95)
        check(controller.completed.sum() == 5L)
        check(controller.expired.sum() == 0L)
        check(controller.failed.sum() == 0L)
        check(controller.queueSize() == 0)
    } finally {
        startLatch.countDown()
        workLatch.countDown()
        executor.shutdownNow()
        controller.close()
    }
}

class OverloadController(
    workers: Int,
    queueCapacity: Int
) : AutoCloseable {

    private val executor = ThreadPoolExecutor(
        workers, workers, 0L, TimeUnit.MILLISECONDS,
        ArrayBlockingQueue(queueCapacity),
        ThreadPoolExecutor.AbortPolicy()
    )

    val admitted = LongAdder()
    val rejected = LongAdder()
    val expired = LongAdder()
    val completed = LongAdder()
    val failed = LongAdder()

    fun submit(
        deadlineNanos: Long,
        task: () -> Unit
    ): CompletableFuture<Unit> {
        val future = CompletableFuture<Unit>()

        try {
            executor.execute {
                if (System.nanoTime() - deadlineNanos >= 0) {
                    expired.increment()
                    future.completeExceptionally(TimeoutException())
                    return@execute
                }

                try {
                    task()
                    completed.increment()
                    future.complete(Unit)
                } catch (e: Exception) {
                    failed.increment()
                    future.completeExceptionally(e)
                }
            }
            admitted.increment()
        } catch (e: RejectedExecutionException) {
            rejected.increment()
            future.completeExceptionally(e)
        }

        return future
    }

    fun queueSize(): Int = executor.queue.size
    fun activeWorkers(): Int = executor.activeCount

    override fun close() {
        executor.shutdown()
    }
}
