package com.example.twirlly

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AColor
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

private const val SITE_URL = "https://twirlly-75313.web.app"

fun profileLink(username: String) = "$SITE_URL/u/$username"

/** A QR code with a small Twirlly mark in the middle. */
fun qrBitmap(text: String, size: Int = 720): Bitmap {
    val hints = mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.H, EncodeHintType.MARGIN to 1)
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, hints)
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    for (x in 0 until size) for (y in 0 until size) bmp.setPixel(x, y, if (m[x, y]) 0xFF0A1030.toInt() else AColor.WHITE)
    val c = Canvas(bmp)
    val p = Paint(Paint.ANTI_ALIAS_FLAG)
    val box = size * 0.2f
    val r = RectF((size - box) / 2, (size - box) / 2, (size + box) / 2, (size + box) / 2)
    p.color = AColor.WHITE; c.drawRoundRect(RectF(r.left - 8, r.top - 8, r.right + 8, r.bottom + 8), 28f, 28f, p)
    p.shader = android.graphics.LinearGradient(r.left, r.top, r.right, r.bottom, 0xFFFF2D87.toInt(), 0xFF7B2FF7.toInt(), android.graphics.Shader.TileMode.CLAMP)
    c.drawRoundRect(r, 24f, 24f, p)
    p.shader = null; p.color = AColor.WHITE
    val tri = android.graphics.Path().apply { moveTo(r.centerX() - box * 0.12f, r.centerY() - box * 0.2f); lineTo(r.centerX() - box * 0.12f, r.centerY() + box * 0.2f); lineTo(r.centerX() + box * 0.22f, r.centerY()); close() }
    c.drawPath(tri, p)
    return bmp
}

/** Opens the camera scanner (no camera permission needed) and gives back the text of the QR code. */
fun scanQr(ctx: Context, onResult: (String) -> Unit) {
    val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).enableAutoZoom().build()
    GmsBarcodeScanning.getClient(ctx, options).startScan()
        .addOnSuccessListener { b -> b.rawValue?.let(onResult) }
        .addOnFailureListener { Toast.makeText(ctx, "Could not open the scanner", Toast.LENGTH_SHORT).show() }
}

/** A Twirlly profile or video link opens inside the app. Anything else opens in the browser. */
fun handleScan(ctx: Context, raw: String) {
    try {
        val uri = Uri.parse(raw.trim())
        if (uri.scheme != "https" && uri.scheme != "twirlly") { Toast.makeText(ctx, "This QR code is not a Twirlly link", Toast.LENGTH_SHORT).show(); return }
        val i = Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (uri.host == "twirlly-75313.web.app" || uri.host == "twirlly-75313.firebaseapp.com" || uri.scheme == "twirlly") i.setPackage(ctx.packageName)
        ctx.startActivity(i)
    } catch (_: Exception) { Toast.makeText(ctx, "Could not open this QR code", Toast.LENGTH_SHORT).show() }
}

/** Your profile as a QR code. A friend scans it and lands on your profile. */
@Composable
fun MyQrDialog(username: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val link = profileLink(username)
    val bmp = remember(link) { qrBitmap(link) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0A1030), Color(0xFF2A0F55), Color(0xFF6A1B9A)))).statusBarsPadding().navigationBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Text("✕", color = Color.White, fontSize = 24.sp, modifier = Modifier.clickable(onClick = onClose).padding(8.dp))
            }
            Spacer(Modifier.weight(1f))
            Column(Modifier.clip(RoundedCornerShape(28.dp)).background(Color.White).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Image(bmp.asImageBitmap(), "QR code", Modifier.size(260.dp))
                Text("@$username", color = Color(0xFF0A1030), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 14.dp))
                Text("Scan to see my profile on Twirlly", color = Color(0xFF6B6B80), fontSize = 12.sp, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.fillMaxWidth().height(54.dp).clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(Color(0xFFFF2D87), Color(0xFF7B2FF7)))).clickable {
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Follow me on Twirlly: $link"), null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                },
                contentAlignment = Alignment.Center
            ) { Text("Share my profile", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
            Box(
                Modifier.padding(top = 10.dp).fillMaxWidth().height(54.dp).clip(RoundedCornerShape(50)).background(Color(0x33FFFFFF)).clickable { scanQr(ctx) { handleScan(ctx, it); onClose() } },
                contentAlignment = Alignment.Center
            ) { Text("📷  Scan a friend's code", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
        }
    }
}
