package com.campuslinx.unofficial.lobby

import android.app.Activity
import android.content.ClipData
import android.content.ContentResolver
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.core.content.FileProvider
import java.io.File
import kotlin.concurrent.thread

internal object RoomImages {
    fun create(text:String):Bitmap=Bitmap.createBitmap(LobbyQr.render(text),
        LobbyQr.SIDE,LobbyQr.SIDE,Bitmap.Config.ARGB_8888)

    fun share(a:Activity,qr:Bitmap,label:String) {
        val cache=File(a.cacheDir,"lobby-invites")
        thread(isDaemon=true,name="Share lobby image") {
            val file=runCatching {
                check(cache.isDirectory || cache.mkdirs())
                val expiry=System.currentTimeMillis()-2*60*60*1000L
                cache.listFiles()?.filter {it.isFile && it.lastModified()<expiry}?.forEach {it.delete()}
                val png=File.createTempFile("CampusLinx-", ".png",cache)
                png.outputStream().buffered().use {check(qr.compress(Bitmap.CompressFormat.PNG,100,it))}
                FileProvider.getUriForFile(a,a.packageName+".lobby",png)
            }
            a.runOnUiThread {
                if(a.isFinishing || a.isDestroyed)return@runOnUiThread
                runCatching {
                    val uri=file.getOrThrow()
                    val send=Intent(Intent.ACTION_SEND).apply {
                        type="image/png"
                        putExtra(Intent.EXTRA_STREAM,uri)
                        putExtra(Intent.EXTRA_TITLE,label)
                        clipData=ClipData.newUri(a.contentResolver,label,uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    a.startActivity(Intent.createChooser(send,"Share lobby QR"))
                }.onFailure {Toast.makeText(a,"Couldn’t share QR. Try Copy invite.",Toast.LENGTH_LONG).show()}
            }
        }
    }

    private fun read(resolver:ContentResolver,uri:Uri):String? {
        require(uri.scheme==ContentResolver.SCHEME_CONTENT)
        val bounds=BitmapFactory.Options().apply { inJustDecodeBounds=true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,bounds) }
        val options=BitmapFactory.Options().apply {
            inSampleSize=LobbyQr.sample(bounds.outWidth,bounds.outHeight)
            inPreferredConfig=Bitmap.Config.ARGB_8888
        }
        val img=resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,options) } ?: return null
        try {
            require(img.width.toLong()*img.height<=3_300_000)
            val pixels=IntArray(img.width*img.height)
            img.getPixels(pixels,0,img.width,0,0,img.width,img.height)
            return LobbyQr.decode(img.width,img.height,pixels)
        }finally{img.recycle()}
    }

    // Both framework and Compose activities use this same single-image picker.
    @Suppress("DEPRECATION")
    fun choose(a:Activity,accept:(String)->Unit) {
        val manager=a.fragmentManager
        if(manager.isStateSaved || manager.findFragmentByTag("lobby_photo")!=null)return
        val picker=LobbyPhotoPicker()
        picker.selected={uri->
            thread(isDaemon=true,name="Read lobby QR"){
                val raw=runCatching { read(a.contentResolver,uri) }.getOrNull()
                a.runOnUiThread {
                    if(a.isFinishing || a.isDestroyed)return@runOnUiThread
                    if(raw==null)Toast.makeText(a,"No QR found. Choose the full image or paste the invite.",Toast.LENGTH_LONG).show()
                    else accept(raw)
                }
            }
        }
        manager.beginTransaction().add(picker,"lobby_photo").commitNow()
        val intent=PickVisualMedia().createIntent(a,PickVisualMediaRequest(PickVisualMedia.ImageOnly))
        runCatching {picker.startActivityForResult(intent,1)}.onFailure {
            manager.beginTransaction().remove(picker).commitAllowingStateLoss()
            Toast.makeText(a,"Photo picker unavailable. Try Scan QR or Paste invite.",Toast.LENGTH_LONG).show()
        }
    }
}

// Games use different base Activity classes. A temporary framework fragment owns the result
// without changing their back handling, graphics lifecycles or orientation.
@Suppress("DEPRECATION","OVERRIDE_DEPRECATION")
class LobbyPhotoPicker:android.app.Fragment() {
    internal var selected:((Uri)->Unit)?=null
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        if(requestCode!=1)return
        val callback=selected
        selected=null
        fragmentManager?.beginTransaction()?.remove(this)?.commitAllowingStateLoss()
        if(resultCode==Activity.RESULT_OK)data?.data?.let {callback?.invoke(it)}
    }
}
