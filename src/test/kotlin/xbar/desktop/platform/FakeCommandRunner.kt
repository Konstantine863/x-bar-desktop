package xbar.desktop.platform

/** CommandRunner для тестов: запоминает вызовы и отвечает через handler. */
class FakeCommandRunner(
    var handler: (List<String>) -> CommandResult = { CommandResult(127, "", "not found") },
) : CommandRunner {
    val calls = mutableListOf<List<String>>()

    override fun run(command: List<String>): CommandResult {
        calls += command
        return handler(command)
    }
}
