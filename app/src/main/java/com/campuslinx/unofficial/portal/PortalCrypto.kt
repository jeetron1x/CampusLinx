package com.campuslinx.unofficial.portal

import android.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The official SOA student portal encrypts its login requests with AES-128-CBC (PKCS7)
 * and Base64 output, and encrypts the results payload the same way. The key and IV below
 * are the public constants shipped inside the portal's own web page script; they are not
 * user secrets. Everything still goes over HTTPS to soaportals.com only.
 */
internal object PortalCrypto {
    private val key = SecretKeySpec("Js838J6oX057jeTe".toByteArray(Charsets.UTF_8), "AES")
    private val iv = IvParameterSpec("2245985142145674".toByteArray(Charsets.UTF_8))

    fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, key, iv)
        return Base64.encodeToString(cipher.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    fun decrypt(base64: String): String {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, key, iv)
        val clean = base64.trim().trim('"')
        return String(cipher.doFinal(Base64.decode(clean, Base64.DEFAULT)), Charsets.UTF_8)
    }
}
