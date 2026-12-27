package com.campuslinx.unofficial.lobby

import android.app.Activity
import android.app.Dialog
import android.content.*
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import com.campuslinx.unofficial.R
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.*

internal object RoomUi {
    private val sessions=java.util.WeakHashMap<Activity,Any>()
    private const val gold=0xffffc05b.toInt()
    private fun Activity.dp(n:Int)=(resources.displayMetrics.density*n).toInt()
    private fun Activity.alive()=!isFinishing && !isDestroyed
    private fun Activity.msg(s:String)=Toast.makeText(this,s,Toast.LENGTH_LONG).show()
    private fun panel(a:Activity, title:String, hint:String, build:LinearLayout.(Dialog)->Unit):Dialog {
        val dialog=Dialog(a,android.R.style.Theme_Material_Dialog_NoActionBar)
        val root=LinearLayout(a).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(a.dp(18),a.dp(14),a.dp(18),a.dp(14))
            background=GradientDrawable().apply {setColor(0xff090909.toInt());cornerRadius=a.dp(18).toFloat();setStroke(2,0xff454541.toInt())}
        }
        dialog.setContentView(ScrollView(a).apply { addView(root) })
        root.addView(TextView(a).apply {text=title;textSize=21f;setTextColor(Color.WHITE);setTypeface(null,Typeface.BOLD)})
        root.addView(TextView(a).apply {text=hint;textSize=13f;setTextColor(0xffc2c2ba.toInt());setPadding(0,6,0,a.dp(6))})
        root.build(dialog)
        dialog.window?.apply {setBackgroundDrawableResource(android.R.color.transparent);setDimAmount(.78f)}
        dialog.show()
        dialog.window?.setLayout(minOf(a.resources.displayMetrics.widthPixels-a.dp(16),a.dp(500)),WindowManager.LayoutParams.WRAP_CONTENT)
        return dialog
    }
    private fun LinearLayout.action(label:String,primary:Boolean=false,run:()->Unit) {
        addView(Button(context).apply {
            isAllCaps=false;text=label;textSize=14f
            setTextColor(if(primary) Color.BLACK else Color.WHITE)
            background=GradientDrawable().apply {setColor(if(primary) gold else 0xff222220.toInt());cornerRadius=28f}
            setOnClickListener {run()}
        },LinearLayout.LayoutParams(-1,(44*resources.displayMetrics.density).toInt()).apply {topMargin=(6*resources.displayMetrics.density).toInt()})
    }
    fun host(a:Activity,game:String,open:(String)->Unit,invite:()->String?,visible:()->Boolean={true}) {
        val prefs=a.getSharedPreferences("game_relay",0)
        fun start(domain:String) {
            val session=Any()
            sessions[a]=session
            open(domain)
            val root=a.window.decorView as ViewGroup
            var attempts=0
            val check=object:Runnable {
                override fun run() {
                    if(!a.alive() || sessions[a]!==session)return
                    val value=invite() ?: return
                    if(value.isEmpty()){
                        if(++attempts<140) root.postDelayed(this,130) else a.msg("Room setup is taking longer than expected. Check your connection.")
                        return
                    }
                    val text=LobbyQr.payload(game,value)
                    if(domain.isNotEmpty())prefs.edit().putString("domain",domain).apply()
                    var popup:Dialog?=null
                    val chip=Button(a).apply {
                        this.text="QR";textSize=11f;setTextColor(gold);setPadding(0,0,0,0)
                        background=GradientDrawable().apply {setColor(0xe5101010.toInt());cornerRadius=24f}
                        setOnClickListener { popup=display(a,game,text,domain) }
                    }
                    root.addView(chip,FrameLayout.LayoutParams(a.dp(44),a.dp(34),Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {topMargin=a.dp(2)})
                    if(visible()) popup=display(a,game,text,domain)
                    chip.post(object:Runnable {
                        override fun run() {
                            if(!a.alive() || sessions[a]!==session || invite()!=value){
                                root.removeView(chip)
                                if(a.alive())popup?.dismiss()
                            } else {
                                val show=visible()
                                chip.visibility=if(show) View.VISIBLE else View.GONE
                                if(!show)popup?.dismiss()
                                chip.postDelayed(this,350)
                            }
                        }
                    })
                }
            }
            root.post(check)
        }
        val relay=runCatching {
            LobbyNet.server(a.getString(R.string.default_game_relay).ifBlank {prefs.getString("domain","").orEmpty()})
        }.getOrDefault("")
        fun setup(){
            panel(a,"Set up Internet QR","This preview needs a running CampusLinx relay. Enter its trusted domain once. Friends only need your QR.") { box ->
                val field=EditText(a).apply {
                    isSingleLine=true
                    hint="Relay domain"
                    inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
                    setText(relay)
                }
                addView(field)
                action("Create Internet QR",true) {
                    val value=runCatching {LobbyNet.server(field.text.toString())}.getOrNull()
                    if(value==null)field.error="Use a domain without a protocol, port or path"
                    else {box.dismiss();start(value)}
                }
            }
        }
        val hint=if(relay.isBlank())"Use Internet QR for separate mobile data. The host sets up the relay once."
            else "Internet QR works on separate networks. Game traffic passes through $relay."
        panel(a,"Host a match",hint) { dialog ->
            action("Internet QR  ·  Mobile data",true){
                dialog.dismiss()
                if(relay.isEmpty())setup() else start(relay)
            }
            action("Local QR  ·  Same Wi-Fi or hotspot"){dialog.dismiss();start("")}
            if(relay.isNotBlank() && a.getString(R.string.default_game_relay).isBlank())action("Change relay"){dialog.dismiss();setup()}
        }
    }
    private fun display(a:Activity,game:String,text:String,domain:String):Dialog {
        val image=RoomImages.create(text)
        val title=(if(domain.isBlank())"Local QR" else "Internet QR")+"  /  "+game.replace('_',' ')
        val hint=if(domain.isBlank())"Use the same trusted Wi-Fi or hotspot. Local traffic is unencrypted."
            else "Friends can scan this QR or open the shared image on mobile data. Relay · $domain"
        return panel(a,title,hint) { box ->
            val row=LinearLayout(a)
            val side=minOf(a.dp(200),a.resources.displayMetrics.heightPixels-a.dp(121),a.resources.displayMetrics.widthPixels/2).coerceAtLeast(a.dp(134))
            row.addView(ImageView(a).apply {setImageBitmap(image);drawable.isFilterBitmap=false;contentDescription="Lobby QR code"},side,side)
            row.addView(LinearLayout(a).apply {
                orientation=LinearLayout.VERTICAL
                setPadding(a.dp(12),0,0,0)
                action("Share QR image",true) { RoomImages.share(a,image,title) }
                action("Copy invite") {
                    a.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("CampusLinx lobby",text))
                    a.msg("Invite copied")
                }
                action("Done"){box.dismiss()}
            },LinearLayout.LayoutParams(0,-2,1f))
            addView(row)
        }
    }
    fun join(a:Activity,game:String,enter:(String)->Unit) {
        fun accept(raw:String) {
            if(!a.alive()) return
            val code=runCatching {LobbyNet.unpack(raw.trim(),game)}.getOrNull()
            if(code==null){a.msg("Use a valid $game invite. Check the selected game and mode.");return}
            val online=code.count {it=='/'}==2
            val info=if(online)"Mobile data or Wi-Fi works. Join only if you trust the relay at "+code.substringBefore('/')+"."
                else "Use the host’s Wi-Fi or hotspot. Local game traffic is unencrypted."
            panel(a,(if(online)"Internet" else "Local")+"  /  "+game.replace('_',' '),info) { box ->
                action("Join lobby",true){box.dismiss();enter(code)}
                action("Cancel"){box.dismiss()}
            }
        }
        panel(a,"Join a lobby","Scan a nearby QR or open an image from a friend. Internet QR works on separate networks.") { box ->
            action("Scan QR",true){
                box.dismiss()
                val options=GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).enableAutoZoom().build()
                runCatching {
                    GmsBarcodeScanning.getClient(a,options).startScan()
                        .addOnSuccessListener {accept(it.rawValue.orEmpty())}
                        .addOnFailureListener {a.msg("Scanner unavailable. Try Open QR image.")}
                }.onFailure {a.msg("Use Open QR image on this device.")}
            }
            action("Open QR image") {
                box.dismiss()
                RoomImages.choose(a,::accept)
            }
            action("Paste invite") {
                val raw=a.getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                box.dismiss();accept(raw)
            }
        }
    }
}
