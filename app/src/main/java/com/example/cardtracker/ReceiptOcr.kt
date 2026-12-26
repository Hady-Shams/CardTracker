package com.example.cardtracker

import android.content.Context
import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions

/** The Scan receipt button is hidden for now. The reader below is kept as it is for when it is fixed. */
const val RECEIPT_SCAN_BUTTON = false

/** On-device receipt OCR (ML Kit bundled model). Everything is guarded: any failure returns null. */
object ReceiptOcr {
    fun recognize(ctx: Context, bitmap: Bitmap, onDone: (String?) -> Unit) {
        try {
            val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val image = InputImage.fromBitmap(bitmap, 0)
            client.process(image)
                .addOnSuccessListener { r -> onDone(r.text.takeIf { it.isNotBlank() }) }
                .addOnFailureListener { onDone(null) }
                .addOnCompleteListener { runCatching { client.close() } }
        } catch (e: Exception) {
            onDone(null)
        }
    }

    /** Recognize text from a photo stored by Photos (file name), then parse amount + merchant. */
    fun scanStoredPhoto(ctx: Context, photoName: String, onDone: (amount: Double?, merchant: String?) -> Unit) {
        val bmp = try { Photos.load(ctx, photoName) } catch (e: Exception) { null }
        if (bmp == null) { onDone(null, null); return }
        recognize(ctx, bmp) { text ->
            if (text == null) onDone(null, null)
            else { val (a, m) = Analytics.parseReceipt(text); onDone(a, m) }
        }
    }
}
