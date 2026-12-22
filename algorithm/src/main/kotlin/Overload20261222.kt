import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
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

    val startLatch = CountDownLatch(1)

    try {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)

        val futures = (1..6).map {
            controller.submit(deadline) {
                startLatch.await()
            }
        }

        check(controller.admitted.sum() == 5L)
        check(controller.rejected.sum() == 1L)
        check(controller.queueSize().toLong() == 3L)

        startLatch.countDown()

        futures.forEach { future ->
            try {
                future.get(5, TimeUnit.SECONDS)
            } catch (e: ExecutionException) {
                check(e.cause is RejectedExecutionException)
            }
        }

        check(controller.completed.sum() == 5L)
        check(controller.queueSize().toLong() == 0L)
    } finally {
        startLatch.countDown()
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
