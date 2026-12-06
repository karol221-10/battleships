package battleships.cli

import kotlin.system.exitProcess

fun main(args: Array<String>) {
    val exitCode = try {
        Cli(System.out).execute(args)
    } catch (e: UsageException) {
        System.err.println("Error: ${e.message}")
        System.err.println()
        System.err.println(Cli.USAGE)
        2
    }
    exitProcess(exitCode)
}
