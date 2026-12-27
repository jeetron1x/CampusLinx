package com.campuslinx.unofficial.lobby

import java.io.Closeable
import java.net.*
import java.security.SecureRandom
import javax.net.ssl.*

internal object LobbyNet {
    private val random = SecureRandom()
    private val tokenPattern = Regex("[0-9a-f]{48}")
    private val domainPattern = Regex("(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,63}")
    fun token() = ByteArray(24).also(random::nextBytes).joinToString("") { "%02x".format(it.toInt() and 255) }
    fun server(value:String):String {
        val host=value.trim().lowercase()
        require(domainPattern.matches(host) && !host.endsWith(".local") && !host.endsWith(".localhost"))
        return host
    }
    fun lan(value:String,test:Boolean=false):InetAddress {
        val parts=value.split('.')
        require(parts.size==4)
        val ip=InetAddress.getByAddress(parts.map {
            require(it.matches(Regex("[0-9]{1,3}")) && it.toInt() in 0..255)
            it.toInt().toByte()
        }.toByteArray())
        require(ip.isSiteLocalAddress || test && ip.isLoopbackAddress)
        return ip
    }
    fun check(value:String,test:Boolean=false):String {
        val parts=value.split('/')
        require(parts.last().length==6 && parts.last().all { it in '0'..'9' } && parts.last().toInt() in 100000..999999)
        if(parts.size==3) {
            require(server(parts[0])==parts[0] && tokenPattern.matches(parts[1]))
        } else {
            require(parts.size==2 && parts[0].count { it==':' }==1)
            lan(parts[0].substringBefore(':'),test)
            require(parts[0].substringAfter(':').toInt() in 1024..65535)
        }
        return value
    }
    fun unpack(raw:String,game:String):String {
        require(raw.length in 12..400 && raw.startsWith("CLX1|$game|"))
        return check(raw.substringAfter("CLX1|$game|"))
    }
    fun connect(value:String,test:Boolean=false):Socket {
        check(value,test)
        if(value.count { it=='/' }==2)
            return secure(value.substringBefore('/'),"JOIN "+value.split('/')[1])
        val ip=lan(value.substringBefore(':'),test)
        return Socket().apply {
            try { connect(InetSocketAddress(ip,value.substringAfter(':').substringBefore('/').toInt()),4000) }
            catch(e:Exception) { close(); throw e }
        }
    }
    fun secure(domain:String,line:String):Socket {
        if(domain.endsWith(".workers.dev"))return CloudGame.connect(domain,line)
        val raw=Socket()
        try {
            raw.connect(InetSocketAddress(server(domain),443),6000)
            val factory=SSLSocketFactory.getDefault() as SSLSocketFactory
            val tls=factory.createSocket(raw,domain,443,true) as SSLSocket
            tls.soTimeout=9000
            tls.sslParameters=tls.sslParameters.apply { endpointIdentificationAlgorithm="HTTPS" }
            tls.startHandshake()
            tls.tcpNoDelay=true
            tls.getOutputStream().apply { write((line+"\n").toByteArray());flush() }
            require(tls.getInputStream().read()==1)
            return tls
        } catch(e:Exception) { raw.close();throw e }
    }
}

internal class RoomListener(test:Boolean,backlog:Int,private val domain:String=""):Closeable {
    private val local=if(domain.isEmpty()) ServerSocket(0,backlog,if(test) InetAddress.getByName("127.0.0.1") else
        NetworkInterface.getNetworkInterfaces().toList()
            .filter { it.isUp && !it.isLoopback && (it.name.startsWith("wlan") || it.name.startsWith("ap") || it.name.startsWith("eth") || it.name.startsWith("swlan") || it.name.startsWith("softap")) }
            .flatMap { it.inetAddresses.toList() }.first { it is Inet4Address && it.isSiteLocalAddress }) else null
    private val room=LobbyNet.token()
    private val owner=LobbyNet.token()
    val key=100000+SecureRandom().nextInt(900000)
    private fun waitSocket()=LobbyNet.secure(domain,"HOST $room $owner")
    @Volatile private var pending=if(local==null) waitSocket() else null
    @Volatile private var closed=false
    val invite=if(local!=null) "${local.inetAddress.hostAddress}:${local.localPort}/$key" else "$domain/$room/$key"
    fun accept():Socket {
        local?.let { return it.accept() }
        val socket=pending ?: waitSocket().also { pending=it }
        try {
            check(!closed)
            socket.soTimeout=if(socket is CloudGame) 30*60*1000 else 65000
            val input=socket.getInputStream()
            while(!closed) when(input.read()) {
                0 -> continue
                2 -> { pending=null; return socket }
                else -> error("Room closed")
            }
            error("Room closed")
        } catch(e:Exception) {socket.close();throw e}
    }
    override fun close() { closed=true;local?.close();pending?.close() }
}
