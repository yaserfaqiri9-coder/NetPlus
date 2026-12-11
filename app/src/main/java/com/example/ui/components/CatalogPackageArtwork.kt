package com.example.ui.components

import android.graphics.Canvas as NativeCanvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.example.domain.model.ProductPackage
import kotlin.math.min

private enum class PackageArtworkKind(
    val light: Int, val accent: Int, val dark: Int, val soft: Int, val text: String
) {
    Uc(0xffffedaa.toInt(), 0xffe4a225.toInt(), 0xff824008.toInt(), 0xfffff7de.toInt(), "UC"),
    Gem(0xffb8fbff.toInt(), 0xff55a8e7.toInt(), 0xff5b3dc6.toInt(), 0xffeef1ff.toInt(), ""),
    Cp(0xffffe4a4.toInt(), 0xffefa83d.toInt(), 0xffa3430c.toInt(), 0xfffff3e4.toInt(), "CP"),
    Data(0xffe2f8ff.toInt(), 0xff58b7ee.toInt(), 0xff144cca.toInt(), 0xffeaf7ff.toInt(), ""),
    Recharge(0xffe6fff4.toInt(), 0xff42cd9b.toInt(), 0xff05855d.toInt(), 0xffebfaf3.toInt(), "+"),
    Digital(0xfff3deff.toInt(), 0xffb387ee.toInt(), 0xff6336bf.toInt(), 0xfff6efff.toInt(), ""),
    Generic(0xffe0ecff.toInt(), 0xff8ca5ef.toInt(), 0xff414fbf.toInt(), 0xfff0f3ff.toInt(), "")
}

private val skuDigits = Regex("[0-9۰-۹٠-٩]+(?:[.,٫][0-9۰-۹٠-٩]+)?(?:\\s*\\+\\s*[0-9۰-۹٠-٩]+)?")
private val skuUcWord = Regex("\\buc\\b")
private val skuCpWord = Regex("\\bcp\\b")

/** Original local artwork. The icon family describes the product, never an official brand mark. */
@Composable
fun CatalogPackageArtwork(product: ProductPackage, modifier: Modifier = Modifier) {
    val key = product.imageKey.orEmpty().lowercase()
    com.example.data.remote.catalogArtworkUrl(key)?.let { artwork ->
        coil.compose.AsyncImage(model = artwork, contentDescription = product.title,
            contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = modifier)
        return
    }
    val selected = when(key){
        "np_internet" -> com.example.R.drawable.ref_wifi
        "np_recharge" -> com.example.R.drawable.ref_charge
        "np_digital" -> com.example.R.drawable.ref_other
        else -> drawableForImageKey(key)
    }
    if(selected!=null){
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(selected),product.title,
            modifier=modifier,contentScale=androidx.compose.ui.layout.ContentScale.Fit)
        return
    }
    val hint = "${product.gameId} ${product.imageKey} ${product.title}".lowercase()
    val quantity = product.amountLabel.filter(Char::isDigit).toLongOrNull() ?: product.title.filter(Char::isDigit).toLongOrNull() ?: 0L
    val art = when {
        "pubg" in hint || "uc" in hint -> when { quantity >= 8100 -> com.example.R.drawable.ref_uc6; quantity >= 3850 -> com.example.R.drawable.ref_uc5; quantity >= 1800 -> com.example.R.drawable.ref_uc4; quantity >= 600 -> com.example.R.drawable.ref_uc3; quantity >= 300 -> com.example.R.drawable.ref_uc2; else -> com.example.R.drawable.ref_uc1 }
        "internet" in hint -> com.example.R.drawable.ref_wifi
        "recharge" in hint -> com.example.R.drawable.ref_charge
        "freefire" in hint || "free fire" in hint -> com.example.R.drawable.ref_gamefree
        "cod" in hint -> com.example.R.drawable.ref_gamecod
        else -> com.example.R.drawable.ref_other
    }
    androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(art), product.title, modifier = modifier,
        contentScale = androidx.compose.ui.layout.ContentScale.Fit)

}

private class PackagePainter(
    private val canvas: NativeCanvas,
    private val kind: PackageArtworkKind,
    private val variation: Int
) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val white = 0xffffffff.toInt()
    private val tilt = ((variation % 7) - 3) * 2f

    fun draw(amount: String?) {
        gradient(15f, 2f, 102f, 73f, 0x00ffffff, kind.soft, 0x00ffffff)
        canvas.drawOval(8f, 5f, 112f, 80f, p)
        fill((kind.accent and 0x00ffffff) or 0x23000000)
        canvas.drawOval(27f, 65f, 95f, 74f, p)
        sparkle(21f + variation % 9, 25f, 3f + variation % 2)
        sparkle(91f + variation % 5, 18f + variation % 7, 3.5f)
        sparkle(97f, 51f - variation % 6, 2.5f)
        fill((kind.dark and 0x00ffffff) or 0x4b000000)
        canvas.drawCircle(28f + variation % 6, 52f, 1.5f, p)

        when (kind) {
            PackageArtworkKind.Uc, PackageArtworkKind.Cp -> tokens(amount)
            PackageArtworkKind.Gem -> gems()
            PackageArtworkKind.Data -> data()
            PackageArtworkKind.Recharge -> recharge()
            PackageArtworkKind.Digital, PackageArtworkKind.Generic -> card()
        }
        if (amount != null && kind != PackageArtworkKind.Uc && kind != PackageArtworkKind.Cp) {
            val half = if (amount.length > 4) 19f else 15f
            fill(white)
            canvas.drawRoundRect(60f - half, 67f, 60f + half, 81f, 7f, 7f, p)
            label(amount, 60f, 77f, if (amount.length > 4) 8f else 9f, kind.dark)
        }
    }

    private fun tokens(amount: String?) {
        val count = 2 + variation % 4
        repeat(count) { idx ->
            val y = 61f - 4f * idx
            gradient(30f, y, 68f, y + 4f, kind.dark, kind.accent, kind.dark)
            canvas.drawOval(27f, y - 7f, 71f, y + 7f, p)
            gradient(35f, y - 7f, 61f, y + 3f, kind.light, kind.accent)
            canvas.drawOval(27f, y - 8f, 71f, y + 3f, p)
            stroke(0x9affffff.toInt(), 0.75f)
            canvas.drawOval(31f, y - 6f, 67f, y + 1f, p)
        }
        canvas.save()
        canvas.rotate(17f + tilt, 69f, 44f)
        gradient(51f, 17f, 88f, 64f, kind.dark, kind.accent, kind.dark)
        canvas.drawOval(48f, 14f, 94f, 71f, p)
        gradient(49f, 17f, 90f, 67f, white, kind.light, kind.accent, kind.dark)
        canvas.drawOval(46f, 11f, 91f, 68f, p)
        gradient(55f, 24f, 81f, 61f, kind.accent, kind.light, kind.accent)
        canvas.drawOval(51f, 17f, 86f, 62f, p)
        stroke(0xa6ffffff.toInt(), 1.1f)
        canvas.drawOval(50.5f, 16.5f, 87f, 62.5f, p)
        val quantity = amount?.takeIf { it.length <= 5 }
        label(kind.text, 68.5f, if (quantity == null) 45f else 38.5f, 14f, kind.dark)
        if (quantity != null) label(quantity, 68.5f, 51.5f, if (quantity.length > 3) 8.5f else 10.5f, kind.dark)
        canvas.restore()
        if (amount != null && amount.length > 5) {
            fill(white)
            canvas.drawRoundRect(40f, 66f, 80f, 80f, 7f, 7f, p)
            label(amount, 60f, 76f, 8f, kind.dark)
        }
    }

    private fun gems() {
        gem(26f - (variation % 5), 39f, .65f)
        gem(77f + (variation % 5), 40f - variation % 8, .55f)
        gem(39f, 18f, 1.04f + (variation % 3) * .05f)
    }

    private fun gem(x: Float, y: Float, scale: Float) {
        canvas.save()
        canvas.translate(x, y)
        canvas.scale(scale, scale)
        gradient(0f, 0f, 42f, 42f, kind.light, kind.accent, kind.dark)
        polygon(0f, 15f, 11f, 0f, 33f, 0f, 44f, 15f, 22f, 42f)
        fill(0x72ffffff)
        polygon(11f, 0f, 33f, 0f, 27f, 15f, 15f, 15f)
        fill(0x45ffffff)
        polygon(0f, 15f, 15f, 15f, 22f, 42f)
        fill(0x613b2291)
        polygon(27f, 15f, 44f, 15f, 22f, 42f)
        stroke(0x7fffffff, .95f)
        canvas.drawLine(1f, 15f, 43f, 15f, p)
        canvas.restore()
    }

    private fun data() {
        canvas.save()
        canvas.rotate(tilt, 59f, 42f)
        gradient(29f, 11f, 88f, 69f, white, kind.light, kind.accent)
        canvas.drawRoundRect(30f, 15f, 90f, 66f, 14f, 14f, p)
        stroke(0xffe0f5ff.toInt(), 2.2f)
        canvas.drawRoundRect(32f, 17f, 88f, 64f, 12f, 12f, p)
        stroke(kind.dark, 3.2f)
        canvas.drawArc(42f, 28f, 78f, 62f, 222f, 96f, false, p)
        canvas.drawArc(48f, 34f, 72f, 56f, 224f, 92f, false, p)
        canvas.drawArc(54f, 40f, 66f, 52f, 220f, 100f, false, p)
        fill(kind.dark)
        canvas.drawCircle(60f, 49f, 2.35f, p)
        canvas.restore()
    }

    private fun recharge() {
        canvas.save()
        canvas.rotate(tilt - 6f, 59f, 42f)
        gradient(36f, 13f, 80f, 64f, kind.light, kind.accent, kind.dark)
        canvas.drawRoundRect(42f, 12f, 76f, 68f, 8f, 8f, p)
        fill(white)
        canvas.drawRoundRect(45f, 16f, 73f, 60f, 5f, 5f, p)
        fill(kind.dark)
        polygon(62f, 22f, 50f, 41f, 58f, 41f, 54f, 53f, 68f, 34f, 60f, 34f)
        fill(kind.light)
        canvas.drawCircle(59f, 64f, 1.55f, p)
        canvas.restore()
        gradient(73f, 40f, 87f, 62f, kind.light, kind.accent)
        canvas.drawCircle(81f, 53f, 11f, p)
        label("+", 81f, 57f, 14f, kind.dark)
    }

    private fun card() {
        canvas.save()
        canvas.rotate(tilt - 10f, 61f, 42f)
        gradient(28f, 18f, 92f, 68f, kind.light, kind.accent, kind.dark)
        canvas.drawRoundRect(29f, 22f, 95f, 62f, 9f, 9f, p)
        stroke(0x70ffffff, 1.3f)
        canvas.drawRoundRect(30.5f, 23.5f, 93.5f, 60.5f, 8f, 8f, p)
        fill(0xeaffffff.toInt())
        canvas.drawRoundRect(38f, 34f, 54f, 46f, 2.5f, 2.5f, p)
        stroke((kind.dark and 0x00ffffff) or 0x73000000, .8f)
        canvas.drawLine(42f, 34f, 42f, 46f, p)
        canvas.drawLine(49f, 34f, 49f, 46f, p)
        canvas.drawLine(38f, 40f, 54f, 40f, p)
        stroke(0xcaffffff.toInt(), 2f)
        canvas.drawLine(62f, 44f, 85f, 44f, p)
        canvas.drawLine(62f, 50f, 77f + variation % 7, 50f, p)
        canvas.restore()
    }

    private fun sparkle(x: Float, y: Float, extent: Float) {
        fill((kind.accent and 0x00ffffff) or 0xaa000000.toInt())
        polygon(x, y - extent, x + 1f, y - 1f, x + extent, y, x + 1f, y + 1f,
            x, y + extent, x - 1f, y + 1f, x - extent, y, x - 1f, y - 1f)
    }

    private fun label(value: String, x: Float, baseline: Float, size: Float, color: Int) {
        fill(color)
        p.typeface = Typeface.DEFAULT_BOLD
        p.textSize = size
        p.textAlign = Paint.Align.CENTER
        canvas.drawText(value, x, baseline, p)
    }

    private fun polygon(vararg vertices: Float) {
        val path = Path()
        path.moveTo(vertices[0], vertices[1])
        for (i in 2 until vertices.size step 2) path.lineTo(vertices[i], vertices[i + 1])
        path.close()
        canvas.drawPath(path, p)
    }

    private fun fill(color: Int) {
        p.shader = null
        p.style = Paint.Style.FILL
        p.color = color
    }

    private fun stroke(color: Int, width: Float) {
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = width
        p.strokeCap = Paint.Cap.ROUND
        p.color = color
    }

    private fun gradient(x: Float, y: Float, x2: Float, y2: Float, vararg colors: Int) {
        fill(white)
        p.shader = LinearGradient(x, y, x2, y2, colors, null, Shader.TileMode.CLAMP)
    }
}

