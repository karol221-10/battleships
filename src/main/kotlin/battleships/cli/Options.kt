package battleships.cli

/** A problem with the command line; reported to the user together with the usage text. */
class UsageException(message: String) : RuntimeException(message)

internal class Options private constructor(private val values: Map<String, String>) {

    fun string(name: String): String? = values[name]

    fun list(name: String): List<String>? {
        val raw = values[name] ?: return null
        val items = raw.split(",").map(String::trim).filter(String::isNotEmpty)
        if (items.isEmpty()) throw UsageException("--$name expects a comma-separated list")
        return items
    }

    fun int(name: String): Int? = values[name]?.let {
        it.toIntOrNull() ?: throw UsageException("--$name expects an integer, got '$it'")
    }

    fun long(name: String): Long? = values[name]?.let {
        it.toLongOrNull() ?: throw UsageException("--$name expects an integer, got '$it'")
    }

    companion object {
        fun parse(args: List<String>, allowed: Set<String>): Options {
            val values = LinkedHashMap<String, String>()
            var index = 0
            while (index < args.size) {
                val arg = args[index]
                if (!arg.startsWith("--")) throw UsageException("Unexpected argument '$arg'")
                val parts = arg.removePrefix("--").split("=", limit = 2)
                val name = parts[0]
                if (name !in allowed) throw UsageException("Unknown option --$name")
                val value = parts.getOrNull(1)
                    ?: args.getOrNull(++index)
                    ?: throw UsageException("Option --$name requires a value")
                values[name] = value
                index++
            }
            return Options(values)
        }
    }
}
