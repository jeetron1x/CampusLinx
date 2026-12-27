package com.campuslinx.unofficial.lobby

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import java.io.*
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Each paired WebSocket carries the same ordered bytes as the local game stream. */
internal class CloudGame private constructor():Socket() {
    companion object {
        private val client by lazy {
            OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
                .connectTimeout(6,TimeUnit.SECONDS).pingInterval(25,TimeUnit.SECONDS).build()
        }
        fun connect(domain:String,line:String):CloudGame {
            val parts=line.split(' ')
            val request=Request.Builder().url("wss://"+LobbyNet.server(domain)+"/v1/game")
                .header("X-Campus-Room",parts[1])
            if(parts.first()=="HOST")request.header("X-Campus-Owner",parts[2])
            val socket=CloudGame()
            socket.channel=client.newWebSocket(request.build(),socket.listener)
            try {
                check(socket.inputStream.read()==1)
                return socket
            } catch(e:Exception) {
                socket.channel.cancel()
                socket.close()
                throw e
            }
        }
    }

    private lateinit var channel:WebSocket
    private val ended=AtomicBoolean(false)
    private val chunks=ArrayBlockingQueue<ByteArray>(32)
    @Volatile private var timeout=12000
    private fun finish() {
        if(ended.compareAndSet(false,true))chunks.offer(ByteArray(0))
    }
    private val listener=object:WebSocketListener(){
        override fun onMessage(webSocket:WebSocket,bytes:ByteString) {
            if(bytes.size !in 1..65536 || !chunks.offer(bytes.toByteArray())){
                finish()
                webSocket.cancel()
            }
        }
        override fun onMessage(webSocket:WebSocket,text:String){finish();webSocket.cancel()}
        override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?){finish()}
        override fun onClosing(webSocket:WebSocket,code:Int,reason:String){
            finish()
            webSocket.close(1000,null)
        }
        override fun onClosed(webSocket:WebSocket,code:Int,reason:String){finish()}
    }
    private val source=object:InputStream(){
        private var data=ByteArray(0)
        private var offset=0
        private fun ready():Boolean {
            if(offset<data.size)return true
            if(ended.get() && chunks.isEmpty())return false
            data=chunks.poll(timeout.toLong(),TimeUnit.MILLISECONDS) ?: throw SocketTimeoutException("Room timed out")
            offset=0
            return data.isNotEmpty()
        }
        override fun read()=if(ready())data[offset++].toInt() and 255 else -1
        override fun read(b:ByteArray,off:Int,len:Int):Int {
            if(len==0)return 0
            if(!ready())return -1
            val n=minOf(len,data.size-offset)
            data.copyInto(b,off,offset,offset+n)
            offset+=n
            return n
        }
        override fun close()=this@CloudGame.close()
    }
    private val sink=object:OutputStream(){
        override fun write(b:Int)=write(byteArrayOf(b.toByte()),0,1)
        override fun write(bytes:ByteArray,off:Int,len:Int) {
            if(len==0)return
            if(ended.get() || len>65536 || channel.queueSize()>1_048_576 ||
                !channel.send(bytes.toByteString(off,len)))throw IOException("Room stream closed")
        }
        override fun close()=this@CloudGame.close()
    }
    override fun getInputStream():InputStream=source
    override fun getOutputStream():OutputStream=sink
    override fun setSoTimeout(ms:Int){timeout=ms}
    override fun getSoTimeout()=timeout
    override fun setTcpNoDelay(on:Boolean)=Unit
    override fun isClosed()=ended.get()
    override fun close(){finish();channel.close(1000,null)}
}
