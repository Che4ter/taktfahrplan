package app.taktfahrplan.core.update

import android.content.pm.SigningInfo
import java.io.FileDescriptor
import org.robolectric.annotation.ClassName
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** Without functions, so that the certificates come from Android and not from Robolectric's own shadow. */
@Implements(SigningInfo::class)
class RealSigningInfo

/**
 * Lets Android's signature check read the APK instead of mapping it into memory, which only works on a device. Both
 * ways are Android's own.
 */
@Implements(className = "android.util.apk.MemoryMappedFileDataSource", isInAndroidSdk = false)
class ShadowMemoryMappedFileDataSource {
    private lateinit var reading: Any

    @Implementation
    @Suppress("FunctionName") // reason: Robolectric's name for constructors
    fun __constructor__(file: FileDescriptor, position: Long, size: Long) {
        reading = ReflectionHelpers.callConstructor(
            Class.forName("android.util.apk.ReadFileDataSource"),
            ClassParameter.from(FileDescriptor::class.java, file),
            ClassParameter.from(Long::class.java, position),
            ClassParameter.from(Long::class.java, size),
        )
    }

    @Implementation
    fun size(): Long = ReflectionHelpers.callInstanceMethod(reading, "size")

    @Implementation
    fun feedIntoDataDigester(
        @ClassName("android.util.apk.DataDigester") digester: Any,
        offset: Long,
        size: Int,
    ) {
        ReflectionHelpers.callInstanceMethod<Unit>(
            reading,
            "feedIntoDataDigester",
            ClassParameter.from(Class.forName("android.util.apk.DataDigester"), digester),
            ClassParameter.from(Long::class.java, offset),
            ClassParameter.from(Int::class.java, size),
        )
    }
}
