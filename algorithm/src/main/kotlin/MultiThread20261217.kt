import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicLongArray

val count = AtomicLong(0)

fun issue(): Boolean {
    while (true) {
        val current = count.get()

        if (current >= 100L) {
            return false
        }

        if (count.compareAndSet(current, current + 1)) {
            return true
        }
    }
}

fun measure(gap: Int): Long {
    val counters = AtomicLongArray(gap + 1)
    val ready = CountDownLatch(2)
    val start = CountDownLatch(1)

    val workers = listOf(0, gap).map { index ->
        Thread {
            ready.countDown()
            start.await()

            repeat(1_000_000) {
                counters.incrementAndGet(index)
            }
        }.apply { start() }
    }

    ready.await()

    val begin = System.nanoTime()
    start.countDown()
    workers.forEach { it.join() }

    return System.nanoTime() - begin
}

fun main() {
    val gaps = listOf(0, 1, 8, 16)

    // Warm-up: JIT 최적화 영향 완화
    repeat(3) {
        gaps.forEach { measure(it) }
    }

    val results = gaps.associateWith {
        mutableListOf<Long>()
    }

    // 각 조건을 7회씩 측정
    repeat(7) {
        gaps.shuffled().forEach { gap ->
            results.getValue(gap).add(measure(gap))
        }
    }

    results.forEach { (gap, samples) ->
        val sorted = samples.sorted()

        fun percentile(p: Double): Double {
            val index = (kotlin.math.ceil(p * sorted.size)
                .toInt() - 1).coerceIn(sorted.indices)

            return sorted[index] / 1_000_000.0
        }

        println(
            "gap=$gap, " +
                    "min=${percentile(0.0)}, " +
                    "p25=${percentile(0.25)}, " +
                    "p50=${percentile(0.50)}, " +
                    "p75=${percentile(0.75)}, " +
                    "p95=${percentile(0.95)}, " +
                    "p99=${percentile(0.99)}, " +
                    "max=${percentile(1.0)}"
        )
    }
}
