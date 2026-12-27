package com.campuslinx.unofficial.lobby

import com.google.zxing.*
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel

/** Same payload for camera, shared PNG and clipboard. Validate before showing a join prompt. */
internal object LobbyQr {
    const val SIDE=768
    fun payload(game:String,invite:String):String {
        require(game.matches(Regex("[A-Z0-9_]{1,48}")))
        return "CLX1|$game|"+LobbyNet.check(invite)
    }

    fun render(text:String):IntArray {
        val matrix=QRCodeWriter().encode(text,BarcodeFormat.QR_CODE,SIDE,SIDE,mapOf(
            EncodeHintType.MARGIN to 4,
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.Q
        ))
        return IntArray(SIDE*SIDE){if(matrix[it%SIDE,it/SIDE]) 0xff000000.toInt() else -1}
    }

    fun decode(width:Int,height:Int,pixels:IntArray):String? {
        require(width>0 && height>0 && width.toLong()*height==pixels.size.toLong())
        val source=RGBLuminanceSource(width,height,pixels)
        val bitmap=BinaryBitmap(HybridBinarizer(source))
        fun attempt(hint:DecodeHintType):String? = try {
            QRCodeReader().decode(bitmap,mapOf(hint to true)).text
        } catch(_:ReaderException) { null }
        // Directly shared square PNGs have a uniform quiet zone. Screenshots need finder detection.
        if(width==height)attempt(DecodeHintType.PURE_BARCODE)?.let { return it }
        return attempt(DecodeHintType.TRY_HARDER)
    }

    fun sample(width:Int,height:Int):Int {
        require(width in 1..32768 && height in 1..32768)
        var n=1
        while(maxOf(width,height)>2560*n || width.toLong()*height>3_200_000L*n*n) n*=2
        return n
    }
}
