package com.example.ui.screens

import android.content.Context
import coil.imageLoader
import androidx.core.graphics.drawable.toBitmap
import android.graphics.*
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.material3.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.domain.model.*
import com.example.ui.components.ArianaLogoMark
import com.example.ui.components.formatPersianDateTime
import kotlinx.coroutines.*
import java.io.OutputStream
import com.example.data.remote.JahanApi
import io.ktor.http.HttpMethod
import org.json.JSONObject
import android.provider.MediaStore
import android.content.ContentValues
import android.net.Uri
import android.os.Build
import com.example.ui.components.referenceProviderArtwork

internal data class Receipt(val title:String, val fields:List<Pair<String,String>>, val artwork:Int?=null,val networkLogo:Bitmap?=null)

internal fun Order.receipt() = publicReceipt()

internal fun Order.receiptField(key: String): String? =
    runCatching { JSONObject(receiptInfo.orEmpty()).optString(key) }.getOrNull()
        ?.takeUnless { it.isBlank() || it == "null" }

internal fun LedgerTransaction.receipt() = Receipt("رسید تراکنش",listOf(
    "نوع تراکنش" to type.persianLabel,"مرجع" to referenceId,
    (if(isCredit) "واریز" else "برداشت") to formatCurrencyAmount(amountMinor,currency),
    "مانده قبل" to formatCurrencyAmount(balanceBeforeMinor,currency),
    "مانده بعد" to formatCurrencyAmount(balanceAfterMinor,currency),
    "تاریخ" to formatPersianDateTime(createdAtEpochMs),"شناسه تراکنش" to id))

internal fun DepositRequest.receipt() = Receipt("رسید درخواست شارژ",listOf(
    "نام مشتری" to userName, "شماره پیگیری" to paymentReference,"مبلغ درخواست" to formatCurrencyAmount(amountMinor,currency),
    "وضعیت" to status.persianLabel,"تاریخ درخواست" to formatPersianDateTime(createdAtEpochMs),
    "شناسه درخواست" to id))

@Composable
internal fun JahanReceipt(receipt: Receipt) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember(receipt) { mutableStateOf(false) }
    var busy by remember(receipt) { mutableStateOf(false) }
    var feedback by remember(receipt) { mutableStateOf("") }
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if(uri!=null) scope.launch {
            busy=true
            try {
                withContext(Dispatchers.IO){checkNotNull(context.contentResolver.openOutputStream(uri,"wt")).use { writeReceipt(context,receipt,it) }}
                feedback="رسید ذخیره شد."
            } catch(e:CancellationException){throw e}
            catch(_:Exception){feedback="ذخیرهٔ رسید ممکن نشد."}
            finally{busy=false}
        }
    }
    fun export(share:Boolean){
        if(busy)return
        if(!share && Build.VERSION.SDK_INT<29){
            try{legacy.launch("JahanNet-"+System.currentTimeMillis()+".pdf")}
            catch(_:android.content.ActivityNotFoundException){feedback="برنامهٔ ذخیرهٔ فایل در دسترس نیست."}
            return
        }
        busy=true
        scope.launch {
            try {
                val uri=withContext(Dispatchers.IO){exportReceiptPdf(context,receipt,share)}
                if(share){
                    val send=android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type="application/pdf"
                        putExtra(android.content.Intent.EXTRA_STREAM,uri)
                        clipData=android.content.ClipData.newRawUri("رسید",uri)
                        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(android.content.Intent.createChooser(send,"اشتراک‌گذاری رسید"))
                }else feedback="فایل PDF در پوشهٔ دانلودها / JahanNet ذخیره شد."
            }catch(e:CancellationException){throw e}
            catch(_:Exception){feedback=if(share)"اشتراک‌گذاری ممکن نشد." else "ذخیره نشد. فضای خالی دستگاه را بررسی کنید."}
            finally{busy=false}
        }
    }
    Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally) {
        ReceiptGallery(receipt)
        TextButton(onClick={open=true}){Text("پیش‌نمایش و گزینه‌های PDF")}
    }
    if(open) androidx.compose.ui.window.Dialog(onDismissRequest={open=false}, properties=androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth=false)){
        Surface(modifier=Modifier.fillMaxWidth().padding(12.dp),shape=androidx.compose.foundation.shape.RoundedCornerShape(22.dp)){
            Column(Modifier.padding(12.dp)){
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                    Text("رسید جهان نت",Modifier.weight(1f))
                    TextButton(onClick={open=false}){Text("بستن")}
                }
                val preview by produceState<List<Bitmap>?>(null,receipt){
                    value=withContext(Dispatchers.Default){
                        val pages=mutableListOf<Bitmap>()
                        renderReceipt(context,receipt){
                            if(it>5)return@renderReceipt Canvas()
                            val img=Bitmap.createBitmap(1190,1684,Bitmap.Config.ARGB_8888)
                            pages.add(img)
                            Canvas(img).apply { scale(2f,2f) }
                        }
                        pages
                    }
                }
                Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState())){
                    if(preview==null) LinearProgressIndicator()
                    preview?.forEach { image ->
                        androidx.compose.foundation.Image(image.asImageBitmap(),receipt.title+" "+receipt.fields.joinToString { it.first+" "+it.second },
                            Modifier.fillMaxWidth().aspectRatio(595f/842f))
                    }
                    var more by remember { mutableStateOf(false) }
                    TextButton(onClick={more=!more}){Text(if(more)"بستن" else "گزینه‌های تصویر")}
                    if(more) ReceiptGallery(receipt)
                }
                if(feedback.isNotEmpty()) Text(feedback)
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                    Button(enabled=!busy,onClick={export(false)},modifier=Modifier.weight(1f)){Text("دانلود PDF")}
                    OutlinedButton(enabled=!busy,onClick={export(true)},modifier=Modifier.weight(1f)){Text("اشتراک‌گذاری")}
                }
            }
        }
    }
}

internal fun exportReceiptPdf(context:Context, receipt:Receipt, share:Boolean):Uri {
    val name="JahanNet-"+java.util.UUID.randomUUID()+".pdf"
    if(share){
        val folder=java.io.File(context.cacheDir,"receipt-shares").apply{mkdirs()}
        folder.listFiles()?.filter{it.lastModified()<System.currentTimeMillis()-86400000L}?.forEach{it.delete()}
        val file=java.io.File(folder,name)
        try{
            file.outputStream().use{writeReceipt(context,receipt,it)}
            return androidx.core.content.FileProvider.getUriForFile(context,context.packageName+".identity-files",file)
        }catch(e:Exception){file.delete();throw e}
    }
    if (Build.VERSION.SDK_INT < 29) error("Use the document picker on Android 9 and earlier")
    val resolver=context.contentResolver
    val uri=checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,ContentValues().apply{
        put(MediaStore.MediaColumns.DISPLAY_NAME,name)
        put(MediaStore.MediaColumns.MIME_TYPE,"application/pdf")
        put(MediaStore.MediaColumns.RELATIVE_PATH,android.os.Environment.DIRECTORY_DOWNLOADS+"/JahanNet")
        put(MediaStore.MediaColumns.IS_PENDING,1)
    }))
    try {
        checkNotNull(resolver.openOutputStream(uri)).use{writeReceipt(context,receipt,it)}
        check(resolver.update(uri,ContentValues().apply{put(MediaStore.MediaColumns.IS_PENDING,0)},null,null)==1)
        return uri
    }catch(e:Exception){resolver.delete(uri,null,null);throw e}
}



internal fun writeReceipt(context: Context, receipt: Receipt, stream:OutputStream) {
    val doc=PdfDocument()
    var current:PdfDocument.Page?=null
    try {
        renderReceipt(context,receipt) { index ->
            current?.let { doc.finishPage(it) }
            current=null
            val next=try {doc.startPage(PdfDocument.PageInfo.Builder(595,842,index).create())}
            catch(e:IllegalStateException){throw PdfPageUnavailable(e)}
            current=next
            next.canvas
        }
        doc.finishPage(requireNotNull(current))
        current=null
        doc.writeTo(stream)
    } catch(_:PdfPageUnavailable) {
        // No bytes have been sent to the destination when startPage fails.
        writeImagePdf(context,receipt,stream)
    } finally {
        current?.let { doc.finishPage(it) }
        doc.close()
    }
}

private class PdfPageUnavailable(cause:Throwable):Exception(cause)

internal fun writeImagePdf(context:Context,receipt:Receipt,stream:OutputStream) {
    var count=0
    renderReceipt(context,receipt){count=it;Canvas()}
    require(count in 1..32)
    val offsets=LongArray(3+count*3)
    var size=0L
    fun bytes(data:ByteArray){stream.write(data);size+=data.size}
    fun emit(s:String)=bytes(s.toByteArray(Charsets.US_ASCII))
    fun obj(id:Int){offsets[id]=size;emit("$id 0 obj\n")}
    emit("%PDF-1.4\n")
    obj(1);emit("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
    obj(2);emit("<< /Type /Pages /Count $count /Kids ["+(0 until count).joinToString(" "){(3+it*3).toString()+" 0 R"}+"] >>\nendobj\n")
    val bitmap=Bitmap.createBitmap(1190,1684,Bitmap.Config.ARGB_8888)
    fun finish(index:Int) {
        val page=3+(index-1)*3
        obj(page)
        emit("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Resources << /XObject << /Sheet ${page+1} 0 R >> >> /Contents ${page+2} 0 R >>\nendobj\n")
        val jpg=java.io.ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.JPEG,95,jpg))
        obj(page+1)
        emit("<< /Type /XObject /Subtype /Image /Width 1190 /Height 1684 /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length ${jpg.size()} >>\nstream\n")
        bytes(jpg.toByteArray());emit("\nendstream\nendobj\n")
        val draw="q 595 0 0 842 0 0 cm /Sheet Do Q\n"
        obj(page+2);emit("<< /Length ${draw.length} >>\nstream\n"+draw+"endstream\nendobj\n")
    }
    try {
        renderReceipt(context,receipt){n->
            if(n>1)finish(n-1)
            Canvas(bitmap).apply{scale(2f,2f)}
        }
        finish(count)
    } finally { bitmap.recycle() }
    val start=size
    emit("xref\n0 ${offsets.size}\n0000000000 65535 f \n")
    for(i in 1 until offsets.size)emit(offsets[i].toString().padStart(10,'0')+" 00000 n \n")
    emit("trailer\n<< /Root 1 0 R /Size ${offsets.size} >>\nstartxref\n$start\n%%EOF\n")
}

internal fun renderReceipt(context: Context,receipt: Receipt, startPage:(Int)->Canvas) {
    if (receipt.fields.any { it.second.length>64 || it.second.contains('\n') })
        return renderLongReceipt(context,receipt,startPage)
    val fields=receipt.fields.filter{it.second.isNotBlank()}
    val date=fields.firstOrNull{it.first.startsWith("تاریخ")}?.second.orEmpty()
    val id=fields.firstOrNull{it.first in setOf("شماره سفارش","شناسه تراکنش","شناسه درخواست","شناسه","شماره") }?.second
        ?: fields.firstOrNull{it.first.contains("مرجع")||it.first.contains("پیگیری")}?.second.orEmpty()
    val rows=fields.filterNot{it.first.startsWith("تاریخ") || (id.isNotBlank() && it.second==id && it.first.startsWith("شناسه"))}
    val ok=fields.any{it.first=="وضعیت" && it.second in listOf("موفق","تکمیل شده","تکمیل‌شده","تأیید شده","تأییدشده","تأیید شد")} || receipt.title=="رسید تراکنش"
    val p=TextPaint(Paint.ANTI_ALIAS_FLAG)
    val black=Color.rgb(31,31,31)
    val gray=Color.rgb(95,95,95)
    val line=Color.rgb(226,226,226)
    val bg=Color.rgb(242,242,242)
    val qr=if(id.isBlank()||id.length>180)null else com.google.zxing.qrcode.QRCodeWriter().encode(
        "JahanNet:"+Uri.encode(id),com.google.zxing.BarcodeFormat.QR_CODE,222,222)
    val chunks=rows.chunked(10).ifEmpty{listOf(emptyList())}
    chunks.forEachIndexed { index,part ->
        val c=startPage(index+1)
        fun rect(x:Float,y:Float,w:Float,h:Float,r:Float,color:Int){
            p.style=Paint.Style.FILL;p.color=color;c.drawRoundRect(x,y,x+w,y+h,r,r,p)
        }
        fun label(text:String,x:Float,y:Float,size:Float,bold:Boolean=false,color:Int=black,
                  align:Paint.Align=Paint.Align.CENTER,width:Float=480f){
            p.style=Paint.Style.FILL;p.typeface=if(bold)Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            p.color=color;p.textAlign=align;p.textSize=size
            val clean=text.replace(Regex("[\\u202a-\\u202e\\u2066-\\u2069]"),"")
            val measure=p.measureText(clean)
            if(measure>width)p.textSize=size*width/measure
            c.drawText(clean,x,y-(p.descent()+p.ascent())/2,p)
        }
        c.drawColor(Color.rgb(245,245,245))
        rect(27f,25f,541f,792f,22f,Color.WHITE)
        p.style=Paint.Style.STROKE;p.strokeWidth=6f;p.strokeJoin=Paint.Join.ROUND;p.strokeCap=Paint.Cap.ROUND;p.color=gray
        c.drawPath(Path().apply{
            moveTo(287f,77f);lineTo(287f,93f);lineTo(260f,76f);lineTo(298f,51f)
            lineTo(298f,89f);lineTo(336f,64f);lineTo(309f,47f);lineTo(309f,64f)
        },p)
        receipt.networkLogo?.let { logo ->
            val ratio=42f/maxOf(logo.width,logo.height)
            val w=logo.width*ratio/2;val h=logo.height*ratio/2
            c.drawBitmap(logo,null,RectF(77-w,73-h,77+w,73+h),Paint(Paint.FILTER_BITMAP_FLAG))
        } ?: receipt.artwork?.let { resource ->
            androidx.core.content.ContextCompat.getDrawable(context,resource)?.apply{setBounds(56,52,98,94);draw(c)}
        }
        label(receipt.title,297.5f,128f,34f,true)
        label(date,297.5f,167f,16f,color=gray)
        for(x in 48..542 step 14)rect(x.toFloat(),192f,7f,1.4f,0f,line)
        val pairs=part.chunked(2)
        val rowHeight=291f/maxOf(4,pairs.size)
        pairs.forEachIndexed { row,pair ->
            val y=193f+rowHeight*(row+.5f)
            pair.forEachIndexed { col,(key,value) ->
                val x=if(col==0)524f else 272f
                rect(x-19,y-19,38f,38f,19f,bg)
                p.color=black;p.style=Paint.Style.STROKE;p.strokeWidth=1.8f
                when {
                    key.contains("نام")||key.contains("کننده")||key.contains("گیرنده")||key.contains("مشتری")->{
                        c.drawCircle(x,y-4,3.2f,p);c.drawRoundRect(x-6,y+2,x+6,y+7,3f,3f,p)
                    }
                    key.contains("وضعیت")->{
                        c.drawCircle(x,y,8f,p);c.drawLine(x-4,y,x-1,y+3,p);c.drawLine(x-1,y+3,x+4,y-3,p)
                    }
                    key.contains("مبلغ")||key.contains("مانده")->{
                        c.drawRoundRect(x-8,y-7,x+7,y+7,2f,2f,p);c.drawRect(x,y-3,x+8,y+3,p)
                    }
                    else->{c.drawRect(x-6,y-8,x+6,y+8,p);c.drawLine(x-3,y-2,x+3,y-2,p);c.drawLine(x-3,y+3,x+1,y+3,p)}
                }
                label(key,x-27,y-11,14f,color=gray,align=Paint.Align.RIGHT,width=193f)
                label(value,x-27,y+10,16f,true,black,Paint.Align.RIGHT,193f)
            }
            rect(47f,y+rowHeight/2,501f,1.1f,0f,line)
        }
        rect(47f,504f,244f,234f,13f,line);rect(49f,506f,240f,230f,12f,Color.WHITE)
        rect(306f,504f,242f,234f,13f,line);rect(308f,506f,238f,230f,12f,Color.WHITE)
        if(qr!=null){
            p.color=Color.BLACK;p.isAntiAlias=false
            for(y in 0 until qr.height)for(x in 0 until qr.width)if(qr[x,y])c.drawRect(58f+x,510f+y,59f+x,511f+y,p)
            p.isAntiAlias=true
        }else label("جهان نت",169f,622f,24f,true)
        rect(413f,553f,28f,28f,14f,if(ok)Color.rgb(37,126,69) else gray)
        label(if(ok)"✓" else "i",427f,567f,18f,true,Color.WHITE)
        label("سپاس از اینکه از",427f,613f,20f,true)
        label("جهان نت استفاده",427f,644f,20f,true)
        label("می‌کنید.",427f,675f,20f,true)
        rect(27f,759f,541f,58f,18f,bg)
        label(if(id.isBlank())"جهان نت" else "#"+id,51f,788f,14f,color=gray,align=Paint.Align.LEFT,width=235f)
        label("netplus.novatechsoft.com",544f,788f,14f,color=gray,align=Paint.Align.RIGHT,width=236f)
    }
}



private fun renderLongReceipt(context: Context,receipt: Receipt, startPage:(Int)->Canvas) {
    val logo=requireNotNull(BitmapFactory.decodeResource(context.resources,com.example.R.drawable.jahan_orbit))
    val paint=TextPaint(Paint.ANTI_ALIAS_FLAG)
    try {
            var index=0
            fun page():Canvas {
                val c=startPage(++index)
                c.drawColor(Color.WHITE)
                c.drawBitmap(logo,null,RectF(492f,28f,550f,112f),paint)
                if(receipt.networkLogo!=null) {
                    val logoBitmap=receipt.networkLogo
                    val scale=64f/maxOf(logoBitmap.width,logoBitmap.height)
                    val w=logoBitmap.width*scale/2;val h=logoBitmap.height*scale/2
                    c.drawBitmap(logoBitmap,null,RectF(76-w,66-h,76+w,66+h),Paint(Paint.FILTER_BITMAP_FLAG))
                } else receipt.artwork?.let { res ->
                    val icon=androidx.core.content.ContextCompat.getDrawable(context,res)
                    icon?.setBounds(44,34,108,98);icon?.draw(c)
                }
                paint.color=Color.rgb(15,46,103);paint.textSize=21f;paint.textAlign=Paint.Align.RIGHT
                c.drawText("جهان نت",472f,62f,paint)
                paint.textSize=16f
                c.drawText(receipt.title,472f,94f,paint)
                paint.textSize=12f
                c.drawText("این رسید وضعیت سند را هنگام ذخیره نشان می‌دهد.",550f,804f,paint)
                paint.textAlign=Paint.Align.LEFT
                c.drawText(index.toString(),44f,804f,paint)
                return c
            }
            var sheet=page()
            var y=136
            for ((label,value) in receipt.fields) {
                if (value.isBlank()) continue
                val clean=value.replace(Regex("[\\u202a-\\u202e\\u2066-\\u2069]"),"")
                paint.textSize=16f
                val layout=StaticLayout.Builder.obtain(clean,0,clean.length,paint,500)
                    .setTextDirection(android.text.TextDirectionHeuristics.FIRSTSTRONG_RTL)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
                for (line in 0 until layout.lineCount) {
                    if(y+layout.getLineBottom(line)-layout.getLineTop(line)+40>775) {
                        sheet=page();y=136
                    }
                    val c=sheet
                    if(line==0 || y==136) {
                        paint.color=Color.rgb(12,79,183);paint.textAlign=Paint.Align.RIGHT
                        c.drawText(label,550f,y+16f,paint)
                        paint.textAlign=Paint.Align.LEFT;y+=23
                    }
                    paint.color=Color.rgb(19,37,60)
                    val height=layout.getLineBottom(line)-layout.getLineTop(line)
                    c.save();c.translate(48f,y.toFloat());c.clipRect(0,0,500,height)
                    c.translate(0f,-layout.getLineTop(line).toFloat());layout.draw(c);c.restore()
                    y+=height
                }
                y+=14
            }
    } finally { logo.recycle() }
}

internal fun Order.faceLabel():String {
    val face=receiptInfo?.let { runCatching{JSONObject(it).optString("face").toLongOrNull()}.getOrNull() }
    val unit=runCatching{JSONObject(receiptInfo.orEmpty()).optString("unit")}.getOrDefault("")
    return when {
        face==null -> "مبلغ واقعی نامعلوم"
        unit.isBlank() || unit=="AFN" -> formatCurrencyAmount(face,Currency.AFN)
        else -> "$face $unit"
    }
}
internal fun Order.publicReceipt():Receipt {
    val info=runCatching{JSONObject(receiptInfo.orEmpty())}.getOrNull()
    fun value(k:String)=info?.optString(k)?.takeUnless{it=="null"}.orEmpty()
    val recharge=serviceType==ServiceType.MOBILE_RECHARGE
    val rows=buildList {
        add("نام مشتری" to value("customer"))
        if (info?.optBoolean("for_other") == true || value("customer").isEmpty())
            add("ثبت‌کننده" to value("sender"))
        add("شبکه" to value("network"))
        add("شماره سفارش" to orderNumber);add("نوع خدمات" to productTitle)
        if(!recharge)add("محصول" to packageLabel)
        add("دریافت‌کننده" to recipientId)
        add(if(recharge)"مبلغ شارژ" to faceLabel() else "مبلغ سفارش" to formatCurrencyAmount(priceMinor,currency))
        add("وضعیت" to status.persianLabel);add("تاریخ ثبت" to formatPersianDateTime(createdAtEpochMs))
        add("آخرین تغییر" to formatPersianDateTime(updatedAtEpochMs))
    }
    return Receipt(if(recharge)"رسید شارژ" else "رسید سفارش",rows,referenceProviderArtwork(value("code")))
}

@Composable internal fun OrderReceipt(order:Order){
    var info by remember(order.id,order.receiptInfo){mutableStateOf(order.receiptInfo)}
    var attempt by remember(order.id){mutableIntStateOf(0)}
    var failed by remember(order.id){mutableStateOf(false)}
    LaunchedEffect(order.id,attempt){
        if(info==null && JahanApi.currentUserOrNull()!=null){
            try{info=JahanApi.request(HttpMethod.Get,"/api/receipts/"+order.id).data;failed=false}
            catch(e:CancellationException){throw e}catch(_:Exception){failed=true}
        }
    }
    val current=order.copy(receiptInfo=info)
    if (order.receiptInfo == null) current.receiptField("customer")?.let { Text("نام مشتری: $it") }
    if (failed) Text("اطلاعات کامل رسید دریافت نشد.")
    if(failed)TextButton(onClick={attempt++}){Text("دریافت دوبارهٔ اطلاعات رسید")}
    if(order.serviceType==ServiceType.MOBILE_RECHARGE)Text("مبلغ شارژ: "+current.faceLabel())
    val rate=runCatching{JSONObject(info.orEmpty()).optJSONObject("rate")}.getOrNull()
    if(rate!=null){
        val src=Currency.fromCode(rate.optString("source","AFN"))
        val base=rate.optString("base").toLongOrNull();val quote=rate.optString("quote").toLongOrNull()
        if(base!=null&&quote!=null)Text("نرخ ثبت‌شده: "+formatCurrencyAmount(base,src)+" = "+formatCurrencyAmount(quote,order.currency))
    }
    val context=LocalContext.current
    val key=runCatching{JSONObject(info.orEmpty()).optString("logo")}.getOrNull().orEmpty()
    val url=com.example.data.remote.catalogArtworkUrl(key)
    var logo by remember(url){mutableStateOf<Bitmap?>(null)}
    LaunchedEffect(url){
        if(url!=null){
            val request=coil.request.ImageRequest.Builder(context).data(url).size(360).allowHardware(false).build()
            try{logo=context.imageLoader.execute(request).drawable?.toBitmap()}
            catch(e:CancellationException){throw e}catch(_:Exception){logo=null}
        }
    }
    if(!failed && (info!=null||JahanApi.currentUserOrNull()==null))JahanReceipt(current.publicReceipt().copy(networkLogo=logo))
    else if (!failed) LinearProgressIndicator()
}

@Composable internal fun ReceiptGallery(receipt:Receipt,fieldLogo:String=""){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var saving by remember{mutableStateOf(false)}
    var saved by remember(receipt){mutableStateOf<Uri?>(null)}
    var message by remember(receipt){mutableStateOf("")}
    fun save(){
        if(saving)return
        saving=true;message=""
        scope.launch{
            try{
                val uri=withContext(Dispatchers.IO){
                    val url=com.example.data.remote.catalogArtworkUrl(fieldLogo)
                    val bitmap=if(url==null)null else try{
                        context.imageLoader.execute(coil.request.ImageRequest.Builder(context).data(url).size(360).allowHardware(false).build()).drawable?.toBitmap()
                    }catch(e:CancellationException){throw e}catch(_:Exception){null}
                    saveReceiptImage(context,if(bitmap==null)receipt else receipt.copy(networkLogo=bitmap))
                }
                saved=uri;message="عکس رسید در گالری ذخیره شد."
            }catch(e:CancellationException){throw e}
            catch(_:Exception){message="ذخیره نشد. فضای خالی و مجوز را بررسی و دوباره تلاش کنید."}
            finally{saving=false}
        }
    }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){
        if(it)save() else message="اجازهٔ ذخیره در گالری داده نشد."
    }
    Button(
        enabled=!saving,
        modifier=Modifier.fillMaxWidth().heightIn(min=52.dp).testTag("receipt_download_image"),
        shape=androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
        colors=ButtonDefaults.buttonColors(
            containerColor=androidx.compose.ui.graphics.Color(0xFF1256BC),
            contentColor=androidx.compose.ui.graphics.Color.White
        ),
        contentPadding=PaddingValues(horizontal=12.dp,vertical=10.dp),
        onClick={
            if(Build.VERSION.SDK_INT<29 && context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                !=android.content.pm.PackageManager.PERMISSION_GRANTED) {
                permission.launch(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else save()
        }
    ){
        Icon(Icons.Outlined.Download,contentDescription=null,modifier=Modifier.size(24.dp))
        Spacer(Modifier.width(8.dp))
        Text(if(saving)"در حال ذخیره…" else "دانلود عکس رسید",fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
    }
    if(message.isNotBlank())Text(message)
    saved?.let { uri ->
        TextButton(onClick = {
            val intent=android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type="image/png"
                putExtra(android.content.Intent.EXTRA_STREAM,uri)
                clipData=android.content.ClipData.newRawUri("رسید",uri)
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching { context.startActivity(android.content.Intent.createChooser(intent,"اشتراک رسید")) }
                .onFailure { message="اشتراک رسید ممکن نشد." }
        }) { Text("اشتراک رسید") }
    }
    saved?.let{uri->TextButton(onClick={
        runCatching{context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri,"image/png")
            .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION))}.onFailure{message="عکس را از گالری باز کنید."}
    }){Text("مشاهده عکس")}}
}
internal fun saveReceiptImage(context:Context,receipt:Receipt):Uri{
    val resolver=context.contentResolver
    val values=ContentValues().apply{
        put(MediaStore.Images.Media.DISPLAY_NAME,"JahanNet-"+java.util.UUID.randomUUID()+".png")
        put(MediaStore.Images.Media.MIME_TYPE,"image/png")
        if(Build.VERSION.SDK_INT>=29){
            put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/JahanNet")
            put(MediaStore.Images.Media.IS_PENDING,1)
        }
    }
    val uri=checkNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,values))
    try{
        var pages=0
        renderReceipt(context,receipt){pages=it;Canvas()}
        require(pages in 1..5)
        val bitmap=Bitmap.createBitmap(1190,1684*pages,Bitmap.Config.ARGB_8888)
        try{
            renderReceipt(context,receipt){n->Canvas(bitmap).apply{
                scale(2f,2f);translate(0f,842f*(n-1));clipRect(0,0,595,842)
            }}
            checkNotNull(resolver.openOutputStream(uri)).use{check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))}
        }finally{bitmap.recycle()}
        if(Build.VERSION.SDK_INT>=29)check(resolver.update(uri,ContentValues().apply{put(MediaStore.Images.Media.IS_PENDING,0)},null,null)==1)
        return uri
    }catch(t:Throwable){resolver.delete(uri,null,null);throw t}
}
