package vn.pushcluster.cluster

/**
 * Gói chữ mà app nhạc của đầu xe gửi cho cluster để hiện tên bài hát, dựng theo mô tả của dự án Drive Assist
 * (IHU629G), đã so khớp với gói thật họ ghi được và với thư viện của IHU689G.
 *
 * Gói gồm ba khối: tên bài, ca sĩ, album. Mỗi khối mở bằng 07 và một byte gồm số chữ cùng loại khối.
 */
internal object SongPacket {
    fun encode(title: String, artist: String): ByteArray {
        val first = title.fit(MAX_CHARS).padEnd(MIN_CHARS)
        // Cluster không hiện album, nhưng một khối trống hẳn thì nó bỏ cả gói.
        val album = "".padEnd(MIN_CHARS)
        val second = artist.fit(minOf(MAX_CHARS, MAX_TOTAL - first.length - album.length)).padEnd(MIN_CHARS)
        return PrivateCan.packet(1, block(0, first) + block(1, second) + block(2, album))
    }

    private fun block(kind: Int, text: String) =
        PrivateCan.frames(byteArrayOf(7, ((text.length shl 3) or (kind shl 1)).toByte()), text)

    const val MAX_CHARS = 31

    /** Khối dưới chừng này chữ thì xe này có tổng kiểm tra, xe kia không; thêm dấu cách để khỏi phải phân biệt. */
    const val MIN_CHARS = 4

    /** Nhiều chữ hơn thì thư viện của xe cắt cả ba khối còn 18 chữ. */
    const val MAX_TOTAL = 54
}
