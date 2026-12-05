package no.vardir.spor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream

@RunWith(AndroidJUnit4::class)
class LauncherIconTest {
    @Test fun launcherIconIsSporsAdaptiveIcon() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val info = context.packageManager.getApplicationInfo(context.packageName, 0)
        // Devices configured for round icons report roundIcon here.
        assertTrue(info.icon == R.mipmap.ic_launcher || info.icon == R.mipmap.ic_launcher_round)
        val icon = context.packageManager.getApplicationIcon(info)
        assertTrue(icon is AdaptiveIconDrawable)
        assertNotNull((icon as AdaptiveIconDrawable).monochrome)

        // Render the icon as the launcher would, with this device's mask, for the CI previews.
        val size = 432
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        icon.setBounds(0, 0, size, size)
        icon.draw(Canvas(bitmap))
        val png = ByteArrayOutputStream().also { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }.toByteArray()
        bitmap.recycle()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val (output, input) = automation.executeShellCommandRw("tee /data/local/tmp/spor-icon.png")
        ParcelFileDescriptor.AutoCloseOutputStream(input).use { it.write(png) }
        ParcelFileDescriptor.AutoCloseInputStream(output).use { it.readBytes() }
    }
}
