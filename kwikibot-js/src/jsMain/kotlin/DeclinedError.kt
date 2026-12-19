/** Thrown by a bot whose question was answered no, which ends its run as declined rather than failed. */
@JsExport public class DeclinedError(message: String) : Throwable(message)
