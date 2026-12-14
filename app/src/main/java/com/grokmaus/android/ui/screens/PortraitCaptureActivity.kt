package com.grokmaus.android.ui.screens

import android.app.Activity
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.zxing.BinaryBitmap
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.client.android.Intents
import com.google.zxing.common.HybridBinarizer
import com.grokmaus.android.R
import com.journeyapps.barcodescanner.CaptureManager
import com.journeyapps.barcodescanner.DecoratedBarcodeView
import java.util.concurrent.Executors

class PortraitCaptureActivity : ComponentActivity() {

    private lateinit var capture: CaptureManager
    private lateinit var barcodeScannerView: DecoratedBarcodeView
    private var torchEnabled = false
    private val decodeExecutor = Executors.newSingleThreadExecutor()

    private val galleryPicker = registerForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) decodeQrFromGallery(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_portrait_scan)

        barcodeScannerView = findViewById(R.id.barcode_scanner)
        // Hide default boxy viewfinder & status text in favor of ModernScanOverlayView
        barcodeScannerView.viewFinder?.visibility = View.GONE
        barcodeScannerView.statusView?.visibility = View.GONE

        capture = CaptureManager(this, barcodeScannerView)
        capture.initializeFromIntent(intent, savedInstanceState)
        capture.setShowMissingCameraPermissionDialog(true)
        capture.decode()

        findViewById<ImageButton>(R.id.btn_scan_back).setOnClickListener {
            setResult(Activity.RESULT_CANCELED)
            finish()
        }

        val torchLabel = findViewById<TextView>(R.id.tv_scan_torch)
        findViewById<LinearLayout>(R.id.btn_scan_torch).setOnClickListener {
            torchEnabled = !torchEnabled
            if (torchEnabled) {
                barcodeScannerView.setTorchOn()
                torchLabel.text = "关闭闪光"
            } else {
                barcodeScannerView.setTorchOff()
                torchLabel.text = "手电筒"
            }
        }

        findViewById<LinearLayout>(R.id.btn_scan_gallery).setOnClickListener {
            galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        }
    }

    private fun decodeQrFromGallery(uri: Uri) {
        decodeExecutor.execute {
            val resultText = runCatching {
                contentResolver.openInputStream(uri)?.use { stream ->
                    val opts = BitmapFactory.Options().apply { inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888 }
                    val bmp = BitmapFactory.decodeStream(stream, null, opts) ?: return@use null
                    val width = bmp.width
                    val height = bmp.height
                    val pixels = IntArray(width * height)
                    bmp.getPixels(pixels, 0, width, 0, 0, width, height)
                    val source = RGBLuminanceSource(width, height, pixels)
                    val bitmap = BinaryBitmap(HybridBinarizer(source))
                    MultiFormatReader().decode(bitmap).text
                }
            }.getOrNull()

            runOnUiThread {
                if (!resultText.isNullOrBlank()) {
                    val data = Intent().apply {
                        putExtra(Intents.Scan.RESULT, resultText)
                    }
                    setResult(Activity.RESULT_OK, data)
                    finish()
                } else {
                    Toast.makeText(this, "未在图片中识别到二维码", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        capture.onResume()
    }

    override fun onPause() {
        super.onPause()
        capture.onPause()
    }

    override fun onDestroy() {
        capture.onDestroy()
        decodeExecutor.shutdown()
        super.onDestroy()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        capture.onSaveInstanceState(outState)
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        capture.onRequestPermissionsResult(requestCode, permissions, grantResults)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        return barcodeScannerView.onKeyDown(keyCode, event) || super.onKeyDown(keyCode, event)
    }
}
