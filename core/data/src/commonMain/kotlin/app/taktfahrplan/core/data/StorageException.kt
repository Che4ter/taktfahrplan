package app.taktfahrplan.core.data

/** Reading or writing on the device failed, for example because it is full. */
public class StorageException(cause: Throwable) : Exception("The device storage failed", cause)
