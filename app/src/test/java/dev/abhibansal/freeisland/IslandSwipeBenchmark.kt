package dev.abhibansal.freeisland

/** Opt-in JVM benchmark. See the performance report for the command and scope. */
object IslandSwipeBenchmark {
    @JvmStatic fun main(args: Array<String>) {
        val left = Event.Swipe(-1, 0)
        val right = Event.Swipe(1, 0)
        val kinds = listOf(Kind.NAV, Kind.TIMER, Kind.PROGRESS, Kind.ONGOING)
        for ((count, wrap) in listOf(4 to true, 32 to true, 128 to true, 512 to true, 512 to false)) {
            val island = Island({ IslandSettings() }, { 0 }, "island")
            repeat(count) { i ->
                island.on(Event.Posted(Live("$i", kinds[i % kinds.size], "pkg", icon = null, title = "$i")))
            }
            island.on(right)
            if (!wrap) island.on(right)
            val startingKey = island.state().live?.key
            val iterations = (65_536 / count).coerceAtMost(20_000)
            fun sample(): Long {
                val start = System.nanoTime()
                repeat(iterations) {
                    island.on(left)
                    island.on(right)
                }
                val duration = System.nanoTime() - start
                check(startingKey != null && island.state().live?.key == startingKey)
                return duration / (2L * iterations)
            }
            repeat(4) { sample() }
            val samples = List(7) { sample() }.sorted()
            println("$count ${if (wrap) "wrap" else "tail"} ${samples[3]} ${samples.first()} ${samples.last()}")
        }
    }
}
