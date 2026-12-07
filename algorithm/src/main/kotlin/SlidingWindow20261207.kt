fun main() {
    check(
        solution(requests = longArrayOf(1, 2, 3, 4, 6, 7, 8, 11), k = 2, t = 5) == 5,
    )
    check(
        solution(requests = longArrayOf(0, 5, 10), k = 1, t = 5) == 3
    )
    check(
        solution(requests = longArrayOf(2, 2, 2, 2), k = 2, t = 5) == 2
    )
    check(
        solution(requests = longArrayOf(1, 2, 3, 100), k = 3, t = 10) == 4
    )
    check(
        solution(requests = longArrayOf(1, 2, 3), k = 3, t = 100) == 3
    )
}

fun solution(requests: LongArray, k: Int, t: Long): Int {
    val queue = ArrayDeque<Long>()
    var answer = 0

    for (time in requests) {
        while (queue.isNotEmpty() && queue.first() <= time - t) {
            queue.removeFirst()
        }

        if (queue.size < k) {
            queue.addLast(time)
            answer += 1
        }
    }

    return answer
}
