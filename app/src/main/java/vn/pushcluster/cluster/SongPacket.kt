package vn.pushcluster.cluster

import java.io.ByteArrayOutputStream

/**
 * Gói chữ mà app nhạc của đầu xe gửi cho cluster để hiện tên bài hát, dựng theo mô tả của dự án Drive Assist
 * (IHU629G) và đã so khớp với gói thật họ ghi được.
 *
 * Đầu gói là 01 rồi độ dài phần còn lại (2 byte, byte thấp trước). Sau đó là ba khối: tên bài, ca sĩ, album.
 * Mỗi khối chia thành các khung CAN 8 byte: khung đầu mở bằng 07 và một byte gồm số chữ cùng loại khối, các
 * khung sau mở bằng số thứ tự; tiếp theo là chữ UTF-16LE, rồi một byte tổng kiểm tra.
 */
internal object SongPacket {
    fun encode(title: String, artist: String): ByteArray {
        val first = block(0, title, MAX_CHARS)
        // Cluster không hiện album, nhưng một khối trống hẳn thì nó bỏ cả gói, nên phải có ít nhất một dấu cách.
        val album = block(2, "", 1)
        val room = MAX_FRAMES - (first.size + album.size) / FRAME
        val blocks = first + block(1, artist, minOf(MAX_CHARS, (room * 7 - 2) / 2)) + album
        return byteArrayOf(1, blocks.size.toByte(), (blocks.size shr 8).toByte()) + blocks
    }

    private fun block(kind: Int, text: String, limit: Int): ByteArray {
        val chars = fit(text, limit)
        val out = ByteArrayOutputStream()
        out.write(START)
        out.write((chars.length shl 3) or (kind shl 1))
        for (byte in chars.toByteArray(Charsets.UTF_16LE)) {
            out.openFrame()
            out.write(byte.toInt())
        }
        out.openFrame()
        out.write(out.toByteArray().sum())
        while (out.size() % FRAME != 0) out.write(0)
        return out.toByteArray()
    }

    /** Hết một khung thì mở khung mới bằng số thứ tự của nó. */
    private fun ByteArrayOutputStream.openFrame() {
        if (size() % FRAME == 0) write(size() / FRAME shl 4)
    }

    /** Cắt cho vừa mà không chẻ đôi một chữ gồm hai mã UTF-16. */
    private fun fit(text: String, limit: Int): String {
        val cut = text.take(limit)
        return (if (cut.lastOrNull()?.isHighSurrogate() == true) cut.dropLast(1) else cut).ifEmpty { " " }
    }

    private const val START = 0x07
    private const val FRAME = 8
    private const val MAX_CHARS = 31

    /** App nhạc của xe chưa bao giờ gửi gói dài hơn. */
    private const val MAX_FRAMES = 18
}
