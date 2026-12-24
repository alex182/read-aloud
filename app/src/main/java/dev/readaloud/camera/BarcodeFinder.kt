package dev.readaloud.camera

import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import dev.readaloud.product.Gtin

/** Finds product barcodes (UPC and EAN) in a picture, on the phone, with ML Kit's bundled model. */
class BarcodeFinder {
    private val scanner =
        BarcodeScanning.getClient(
            BarcodeScannerOptions
                .Builder()
                .setBarcodeFormats(
                    Barcode.FORMAT_UPC_A,
                    Barcode.FORMAT_UPC_E,
                    Barcode.FORMAT_EAN_13,
                    Barcode.FORMAT_EAN_8
                ).build()
        )

    fun process(image: InputImage): Task<List<Barcode>> = scanner.process(image)

    fun close() = scanner.close()

    companion object {
        fun codes(found: List<Barcode>): List<String> = found
            .mapNotNull { b -> b.rawValue?.let { Gtin.normalize(it, upcE = b.format == Barcode.FORMAT_UPC_E) } }
            .distinct()
    }
}
