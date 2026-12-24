# Push Cluster

Đưa chỉ dẫn của **Google Maps** (mũi tên, khoảng cách, tên đường, quãng đường và thời gian còn lại)
lên cụm đồng hồ của xe Geely dùng đầu ECARX / Flyme Auto, Android 9.

![Giao diện khi đang dẫn đường](docs/giao-dien.png)

*Chụp trên máy ảo, với Google Maps giả.*

> **Đã chạy trên một xe IHU689G thật** qua đường *ô tên bài hát*: khi dẫn đường bằng Google Maps, cluster
> hiện chỉ dẫn (số mét, hướng rẽ, tên đường) ngay ở thẻ nhạc. Cấu hình đời xe này ghi cluster không có
> trang dẫn đường riêng, nên chỉ dẫn nằm trong thẻ nhạc chứ không phải một mũi tên to riêng. Chi tiết ở
> [IHU689G](docs/CLUSTER-IHU689G.md).

## Điều kiện

- Google Maps chạy **ngay trên màn hình xe** và được phép hiện thông báo. Bản đã đổi tên gói vẫn dùng
  được. Nếu bạn chiếu từ điện thoại (CarPlay, Android Auto…) thì thông báo dẫn đường nằm ở điện thoại,
  app này không thấy.
- Cluster có phần hiện dẫn đường và phần đó đang bật. Không phải xe nào cũng vậy: Coolray đời cũ xuất
  xưởng với phần này tắt, phải nhờ thợ mã hoá lại cluster mới có mũi tên
  ([nguồn, tiếng Nga](https://qttc.github.io/pages/cluster-navigation/)). App không mã hoá, không nạp
  gì vào cluster.

## Chọn bản nào

| | `system` (nên dùng) | `user` |
|---|---|---|
| Đẩy lên cluster ở IHU689G | ghi thẳng, không cần Sunray | ghi thẳng, không cần Sunray |
| Ở đầu xe khác | qua thư viện ECARX, không được thì nhờ Sunray | nhờ Sunray |
| Quyền đọc thông báo | tự cấp khi mở app lần đầu | bạn bật trong Cài đặt của máy |
| Tự bật khi mở xe | có | có |
| Khoá nút **Buộc dừng** | có | không, nhưng bị dừng thì tự chạy lại |

Hai bản không cài đè lên nhau được: gỡ bản này rồi mới cài bản kia.

## Cài đặt

1. Cài APK theo cách bạn đã cài Sunray, hoặc `adb install -r push-cluster-system-release.apk`. Đang có
   bản cũ thì cài đè, không cần gỡ. Gặp `INSTALL_FAILED_SHARED_USER_INCOMPATIBLE` nghĩa là máy đang có
   bản `user`, hãy gỡ nó trước.
2. Mở app một lần. Mục **Trạng thái** phải báo "Quyền đọc thông báo: đã cấp". Nếu chưa, bấm **Cấp quyền
   đọc thông báo**; máy không có màn hình cấp quyền thì chạy:
   ```
   adb shell cmd notification allow_listener vn.pushcluster/vn.pushcluster.gmaps.GoogleMapsListener
   ```
3. [Dò cluster](#dò-cluster) một lần để biết cluster hiện được kiểu nào.
4. Mở Google Maps và bắt đầu dẫn đường. Từ đó app tự chạy mỗi khi mở xe, bạn không cần mở nó nữa.

**Gỡ app:** tắt mục **Luôn chạy** trong app trước, rồi gỡ như app thường. Khi mục đó còn bật, máy sẽ
không cho gỡ.

## Dò cluster

Chỉ làm khi xe đang đỗ.

1. Bật sẵn một bài nhạc, rồi bấm **Dò cluster**. App lần lượt phát từng kiểu đẩy; số mét của mỗi kiểu bắt
   đầu bằng số thứ tự của nó, ví dụ 935 m là kiểu 9.
2. Dùng nút trên vô lăng lật từng trang của cluster, kể cả trang nhạc ♪. Mỗi trang chờ đủ số giây app ghi
   trên màn hình.
3. Thấy số nào thì bấm số đó. App chốt kiểu ấy và từ giờ chỉ dùng nó. Mũi tên có thể rất nhỏ, nằm ở góc
   hay hàng trên cùng.
4. Không thấy gì thì bấm **Không thấy gì ở mọi trang** rồi **Mở báo cáo**. Tắt cửa sổ nổi đang che, lấy
   điện thoại chụp từng trang mã QR. Mã chứa đời máy, cấu hình xe, các hàm của cluster và nhật ký. Trong
   đó có tên đường vừa đi; số khung và toạ độ thì app lọc bỏ.

Đọc báo cáo từ ảnh, trên máy tính:

```
pip install zxing-cpp pillow
python3 tools/doc_bao_cao.py anh1.jpg anh2.jpg
```

Nút **Lưu ra USB** ghi báo cáo kèm thư viện ECARX của xe để tìm sâu hơn. Thư viện đó là của hãng xe,
đừng đăng ở nơi công khai.

## Khi có trục trặc

| Hiện tượng | Cách xử lý |
|---|---|
| **Trạng thái** báo "Google Maps: không tìm thấy" | Bấm **Chọn app bản đồ** rồi chọn app bạn vẫn dùng. |
| **Trạng thái** báo Google Maps "đang bị tắt thông báo" | Bấm **Bật thông báo cho Google Maps**. |
| Bấm mũi tên thử mà cluster không hiện gì | Làm theo mục [Dò cluster](#dò-cluster). |
| Mũi tên thử có lên, Google Maps thì không | Xem **Nhật ký** (hoặc `adb logcat -s PushCluster`): app ghi nguyên văn thông báo và cách nó hiểu. Dòng đó đủ để chỉnh lại bộ đọc. |
| Cluster chỉ hiện khi bạn rời Google Maps | Không bình thường: các bản Google Maps từ 10.43 tới 25.36 đăng thông báo cả khi đang mở toàn màn hình. Gửi báo cáo, trong đó có số phiên bản Google Maps trên xe. |
| Vào hầm thì mũi tên biến mất, chỉ còn dòng chữ | Google Maps mất định vị nên không cho biết khoảng cách. App tạm giấu mũi tên, kẻo cluster ghi 0 m như thể phải rẽ ngay. |
| Tên bài hát bị thay bằng chỉ dẫn mà bạn không muốn | Đổi **Kiểu đẩy** sang "Gói dẫn đường ghi thẳng". |
| Mũi tên sai hoặc trống | Bấm vào biểu tượng ở **Mũi tên đã gặp** rồi chọn hướng đúng, app sẽ nhớ. |
| Chữ hiện ô vuông | Bật **Bỏ dấu tiếng Việt** (mặc định đã bật). |
| Dùng kiểu **Nhờ Sunray** mà không hiện | Trong Sunray bật *Preferences → Navigation on cluster → Instrument cluster output*. Mục này mặc định tắt, và bị khoá khi xe chưa cài Yandex Navigator cho ô tô hoặc 2GIS. |

Khi không chắc hướng rẽ, app để trống mũi tên và vẫn hiện khoảng cách, tên đường. Vòng xuyến có hình riêng
cho từng lối ra khi Google Maps nói rõ lối thứ mấy. Nếu không thì hiện hình chung, kèm hướng ra đọc từ biểu
tượng của Google Maps, ví dụ "Rẽ phải · Điện Biên Phủ".

## Cách hoạt động

Google Maps không có cổng dữ liệu cho app khác, nên app đọc thông báo dẫn đường của nó. App không xin
quyền mạng, không gửi gì ra khỏi xe. Thứ duy nhất app tự ghi vào xe là gói chữ gửi cho cluster; nó không
đụng tới tín hiệu giới hạn tốc độ hay hỗ trợ lái.

```
gmaps/    đọc thông báo → chữ và biểu tượng → NavInfo
nav/      NavInfo, Maneuver: dạng trung gian, không phụ thuộc nguồn hay đích
cluster/  NavInfo → cluster, mỗi lớp …Sink là một kiểu đẩy
system/   giữ app chạy suốt, tự bật khi mở xe
diag/     báo cáo chẩn đoán: mã QR, lưu ra USB
ui/       màn hình trạng thái, thử, tuỳ chọn, dò cluster
```

`cluster/` là phần "đẩy" tách riêng. Muốn thêm nguồn khác, chỉ cần tạo `NavInfo`:

```kotlin
val info = NavInfo(Maneuver.RIGHT, distanceMeters = 200, text = "Lê Lợi")
app.controller.show(info)
app.controller.clear()
```

Đọc thêm: [IHU689G nói chuyện với cluster ra sao](docs/CLUSTER-IHU689G.md),
[Sunray đẩy Yandex lên cluster thế nào](docs/PHAN-TICH-SUNRAY.md).

## Build

Cần JDK 17 trở lên và Android SDK 35.

```
./gradlew assembleRelease
./gradlew testSystemDebugUnitTest testUserDebugUnitTest
```

APK nằm ở `app/build/outputs/apk/system/release` và `app/build/outputs/apk/user/release`. Test chạy
trên máy tính, với ECARX, dịch vụ xe và Sunray giả.

`signing/aosp-platform-test.p12` là khoá mẫu mà AOSP công bố cho mọi người, trùng khoá của firmware
xe; nó không phải bí mật. Cũng vì vậy, ai cũng ký được app cài đè lên app này: chỉ cài APK từ nguồn
bạn tin.

Biểu tượng mũi tên trong `app/src/main/assets/maneuvers` là của Google, giấy phép CC BY 4.0.
