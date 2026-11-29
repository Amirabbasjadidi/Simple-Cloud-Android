package io.github.amirabbasjadidi.simplecloud.auth

import android.os.Bundle
import com.journeyapps.barcodescanner.CaptureActivity
import com.journeyapps.barcodescanner.DecoratedBarcodeView
import com.journeyapps.barcodescanner.camera.CameraSettings

/**
 * ZXing's scanner with continuous autofocus. Its default one-shot "auto" focus never got a QR code
 * on a screen sharp on a moto g73 (Android 14), so nothing decoded. Falls back to auto focus on
 * cameras without continuous focus.
 */
class ScanActivity : CaptureActivity() {
    private lateinit var scanner: DecoratedBarcodeView

    override fun initializeContent(): DecoratedBarcodeView = super.initializeContent().also { scanner = it }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState) // builds the camera settings from the intent; the camera opens in onResume
        scanner.barcodeView.cameraSettings.focusMode = CameraSettings.FocusMode.CONTINUOUS
    }
}
