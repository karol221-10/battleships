package battleships.cli

import kotlin.system.exitProcess

/** Command results go to standard output through [Cli]; everything that went wrong goes to standard error. */
fun main(args: Array<String>) {
    val exitCode = try {
        Cli(System.out).execute(args)
    } catch (e: UsageException) {
        System.err.println("Error: ${e.message}")
        System.err.println()
        System.err.println(Cli.USAGE)
        2
    } catch (e: Exception) {
        System.err.println("Error: command failed: ${args.joinToString(" ")}")
        e.printStackTrace()
        1
    }
    exitProcess(exitCode)
}
