package dev.bunnyloader.steam

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.SocketTimeoutException
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal class SteamCmSession private constructor(private val ws: SteamWebSocket) {
    private var steamId = ANON_STEAM_ID
    private var sessionId = 0
    private var nextJob = SecureRandom().nextInt(1_000_000).toLong() + 1_000

    companion object {
        const val EMSG_MULTI = 1
        const val EMSG_SERVICE_METHOD_RESPONSE = 147
        const val EMSG_SERVICE_METHOD_CALL = 151
        const val EMSG_HEARTBEAT = 703
        const val EMSG_LOGON_RESPONSE = 751
        const val EMSG_GET_DEPOT_KEY = 5438
        const val EMSG_GET_DEPOT_KEY_RESPONSE = 5439
        const val EMSG_LOGON = 5514
        const val EMSG_HELLO = 9805
        const val PROTO_MASK = 0x80000000.toInt()
        const val PROTOCOL_VERSION = 65580
        const val DETAILS_DEADLINE_MS = 20_000L
        const val ANON_STEAM_ID = (1L shl 56) or (10L shl 52)
        fun open(): SteamCmSession {
            val text = SteamCdn.httpGet(SteamPipeSupport.CM_LIST_URL, SteamPipeSupport.MAX_JSON_BYTES)
                ?.decodeToString()
                ?: SteamPipeSupport.fail("a Steam não devolveu a lista de servidores de conexão")
            val endpoints = (SteamWorkshopSupport.responseObject(text)
                ?.get("serverlist") as? JsonArray)
                ?.mapNotNull { entry ->
                    ((entry as? JsonObject)?.get("endpoint") as? JsonPrimitive)
                        ?.contentOrNull
                }?.filter { endpoint ->
                    SteamWorkshopSupport.isHostOrSubdomain(
                        endpoint.substringBeforeLast(':').lowercase(), "steamserver.net",
                    )
                }?.take(6)
                ?: SteamPipeSupport.fail("a Steam não devolveu a lista de servidores de conexão")
            var lastError: Exception? = null
            for (endpoint in endpoints) {
                try {
                    val host = endpoint.substringBeforeLast(':')
                    val port = endpoint.substringAfterLast(':').toInt()
                    val session = SteamCmSession(SteamWebSocket(host, port))
                    session.logonAnonymous()
                    return session
                } catch (e: Exception) {
                    lastError = e
                }
            }
            SteamPipeSupport.fail("não consegui conectar na Steam para baixar o pack" +
                (lastError?.message?.let { " ($it)" } ?: ""))
        }
    }

    fun close() = ws.close()

    private fun logonAnonymous() {
        send(EMSG_HELLO, SteamProto.writer().varint(1, PROTOCOL_VERSION.toLong()).build())
        val body = SteamProto.writer()
            .varint(1, PROTOCOL_VERSION.toLong())
            .string(6, "english")
            .varint(7, 20)
            .build()
        send(EMSG_LOGON, body)
        val (_, header, response) = waitFor(EMSG_LOGON_RESPONSE, jobTarget = null)
        val fields = SteamProto.parse(response)
        val result = SteamProto.long(fields, 1)
        if (result != 1L) {
            SteamPipeSupport.fail("a Steam recusou a conexão anônima para baixar o pack (erro $result)")
        }
        steamId = SteamProto.long(header, 1).takeIf { it != 0L } ?: steamId
        sessionId = SteamProto.long(header, 2).toInt()
    }

    fun depotKey(appId: Long): ByteArray {
        val job = ++nextJob
        val body = SteamProto.writer().varint(1, appId).varint(2, appId).build()
        send(EMSG_GET_DEPOT_KEY, body, jobSource = job)
        val (_, _, response) = waitFor(EMSG_GET_DEPOT_KEY_RESPONSE, job)
        val fields = SteamProto.parse(response)
        if (SteamProto.long(fields, 1) != 1L) {
            SteamPipeSupport.fail("a Steam não entregou a chave para baixar este pack")
        }
        val key = SteamProto.bytes(fields, 3)
        if (key.size != 32) SteamPipeSupport.fail("a Steam entregou uma chave inválida para este pack")
        return key
    }

    fun manifestRequestCode(appId: Long, manifestId: Long): Long {
        val job = ++nextJob
        val body = SteamProto.writer()
            .varint(1, appId)
            .varint(2, appId)
            .varint(3, manifestId)
            .build()
        send(
            EMSG_SERVICE_METHOD_CALL, body, jobSource = job,
            targetJobName = "ContentServerDirectory.GetManifestRequestCode#1",
        )
        val (_, header, response) = waitFor(EMSG_SERVICE_METHOD_RESPONSE, job)
        val result = SteamProto.long(header, 13)
        if (result != 0L && result != 1L) {
            SteamPipeSupport.fail("a Steam recusou o download deste pack (erro $result)")
        }
        val code = SteamProto.long(SteamProto.parse(response), 1)
        if (code == 0L) SteamPipeSupport.fail("a Steam não autorizou o download deste pack")
        return code
    }

    fun itemDetails(id: Long): ByteArray {
        val job = ++nextJob
        val body = SteamProto.writer()
            .fixed64(1, id)
            .varint(3, 1) // extra previews
            .varint(14, SteamWorkshop.TERRARIA_APP_ID)
            .build()
        send(EMSG_SERVICE_METHOD_CALL, body, jobSource = job, targetJobName = "PublishedFile.GetDetails#1")
        val (_, header, response) = waitFor(EMSG_SERVICE_METHOD_RESPONSE, job, DETAILS_DEADLINE_MS)
        val result = SteamProto.long(header, 13)
        if (result != 0L && result != 1L) SteamPipeSupport.fail("a Steam recusou os detalhes deste pack (erro $result)")
        return response
    }

    private fun send(
        emsg: Int,
        body: ByteArray,
        jobSource: Long? = null,
        targetJobName: String? = null,
    ) {
        val header = SteamProto.writer()
            .fixed64(1, steamId)
            .varint(2, sessionId.toLong())
        if (jobSource != null) header.fixed64(10, jobSource)
        if (targetJobName != null) header.string(12, targetJobName)
        val headerBytes = header.build()
        val packet = ByteArrayOutputStream()
        packet.writeInt32Le(emsg or PROTO_MASK)
        packet.writeInt32Le(headerBytes.size)
        packet.write(headerBytes)
        packet.write(body)
        ws.send(packet.toByteArray())
    }

    private fun waitFor(
        wantEmsg: Int,
        jobTarget: Long?,
        waitMs: Long = SteamPipeSupport.CM_DEADLINE_MS,
    ): Triple<Int, List<Pair<Int, Any>>, ByteArray> {
        val deadline = System.currentTimeMillis() + waitMs
        while (System.currentTimeMillis() < deadline) {
            val packet = try {
                ws.recv()
            } catch (e: SocketTimeoutException) {
                send(EMSG_HEARTBEAT, ByteArray(0))
                continue
            }
            for ((emsg, header, body) in unpack(packet)) {
                if (emsg != wantEmsg) continue
                if (jobTarget != null &&
                    SteamProto.long(header, 11) != jobTarget
                ) continue
                return Triple(emsg, header, body)
            }
        }
        SteamPipeSupport.fail("a Steam demorou demais para responder o download do pack")
    }

    private fun unpack(
        packet: ByteArray,
    ): List<Triple<Int, List<Pair<Int, Any>>, ByteArray>> {
        if (packet.size < 8) return emptyList()
        val emsg = SteamPipeSupport.int32Le(packet, 0) and PROTO_MASK.inv()
        val headerLength = SteamPipeSupport.int32Le(packet, 4)
        if (headerLength < 0 || 8 + headerLength > packet.size) return emptyList()
        val header = SteamProto.parse(packet.copyOfRange(8, 8 + headerLength))
        val body = packet.copyOfRange(8 + headerLength, packet.size)
        if (emsg != EMSG_MULTI) return listOf(Triple(emsg, header, body))
        val fields = SteamProto.parse(body)
        var inner = SteamProto.bytes(fields, 2)
        if (SteamProto.long(fields, 1) > 0) {
            inner = GZIPInputStream(ByteArrayInputStream(inner)).use {
                SteamPipeSupport.readCapped(it, 16L shl 20) ?: SteamPipeSupport.fail("resposta da Steam grande demais")
            }
        }
        val out = mutableListOf<Triple<Int, List<Pair<Int, Any>>, ByteArray>>()
        var offset = 0
        while (offset + 4 <= inner.size) {
            val length = SteamPipeSupport.int32Le(inner, offset)
            offset += 4
            if (length < 0 || offset + length > inner.size) break
            out += unpack(inner.copyOfRange(offset, offset + length))
            offset += length
        }
        return out
    }
}

private fun ByteArrayOutputStream.writeInt32Le(value: Int) {
    write(value and 0xFF)
    write((value ushr 8) and 0xFF)
    write((value ushr 16) and 0xFF)
    write((value ushr 24) and 0xFF)
}
