package vn.pushcluster.cluster

/**
 * Các cách đưa chỉ dẫn lên cluster. Không có tài liệu nào nói đời xe nào nghe cách nào, nên khi dò, cách
 * thứ [number] luôn gửi số mét bắt đầu bằng chữ số đó: nhìn cluster là biết cách nào ăn.
 */
enum class Route(val label: String) {
    AUTO("Tự động"),

    /** Gói dẫn đường gộp: cách Sunray dùng cho cluster của IHU624G, 628G và 634G. */
    CARD("Gói dẫn đường, như Sunray"),

    /** Mũi tên, số mét, tên đường gửi rời: cách Sunray dùng cho HUD của IHU623G. */
    PARTS("Từng lệnh rời, như HUD của Sunray"),

    /** Báo đủ các mốc của một phiên dẫn đường: cách đã chạy trên Lynk & Co và xe Geely nền FX11. */
    SESSION("Trọn phiên dẫn đường"),

    /** Vài dòng xe có thư viện của chính Geely, cùng tên hàm với ECARX. */
    GEELY("Thư viện riêng của Geely"),

    /** Bản tin của bản đồ AMap: cách đã chạy trên Coolray đời cũ. */
    AMAP("Bản tin AMap"),

    SUNRAY("Nhờ Sunray"),

    /** Cluster là một màn hình phụ của Android, app tự vẽ lên đó. */
    SCREEN("Vẽ lên màn hình phụ"),

    /** Viết chỉ dẫn vào chỗ cluster hiện tên bài hát: cách đã chạy trên Geely dùng IHU629G. */
    SONG("Ô tên bài hát"),

    /** Cũng gói dẫn đường của [CARD], nhưng app tự dựng và ghi thẳng: cách đi của IHU689G. */
    PACKET("Gói dẫn đường ghi thẳng");

    val number: Int get() = ordinal
}
