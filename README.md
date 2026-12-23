# Push Cluster

Đưa chỉ dẫn của **Google Maps** (mũi tên, khoảng cách, tên đường, quãng đường và thời gian còn lại)
lên cụm đồng hồ của xe Geely dùng đầu ECARX / Flyme Auto, Android 9. Phần đẩy lên cluster làm theo
cách của Sunray với Yandex Maps, xem [phân tích](docs/PHAN-TICH-SUNRAY.md).

![Giao diện khi đang dẫn đường](docs/giao-dien.png)

*Chụp trên máy ảo, với Google Maps và cluster giả.*

> App đã chạy đúng trên máy ảo Android 9 và cho kết quả trùng với Sunray thật, nhưng **chưa thử trên
> xe thật và chưa gặp thông báo thật của Google Maps**. Lần đầu dùng, hãy thử khi xe đang đỗ.

## Điều kiện

Google Maps phải chạy **ngay trên màn hình xe** và được phép hiện thông báo. Nếu bạn chiếu từ điện
thoại (CarPlay, Android Auto…) thì thông báo dẫn đường nằm ở điện thoại, app này không thấy.

## Chọn bản nào

| | `system` (nên dùng) | `user` |
|---|---|---|
| Đẩy lên cluster | trực tiếp, không cần Sunray; nếu không được thì tự nhờ Sunray | nhờ Sunray đẩy hộ |
| Quyền | uid hệ thống, như Sunray | app thường, hợp khi bạn không muốn trao quyền hệ thống |
| Cấp quyền đọc thông báo | bấm một nút | bật trong Cài đặt của máy |

Hai bản không cài đè lên nhau được: gỡ bản này rồi mới cài bản kia.

## Cài đặt

1. Cài APK theo cách bạn đã cài Sunray, hoặc `adb install push-cluster-system-release.apk`. Xe cài
   được Sunray thì cài được bản này. Gặp `INSTALL_FAILED_SHARED_USER_INCOMPATIBLE` nghĩa là máy đang
   có bản kia, hãy gỡ nó trước.
2. Mở app, bấm **Cấp quyền đọc thông báo**. Nếu máy không có màn hình cấp quyền:
   ```
   adb shell cmd notification allow_listener vn.pushcluster/vn.pushcluster.gmaps.GoogleMapsListener
   ```
3. Bấm một mũi tên ở mục **Thử trên cluster**. Cluster phải hiện mũi tên đó và 250 m trong 10 giây.
4. Mở Google Maps và bắt đầu dẫn đường. Từ đó app tự chạy, kể cả sau khi khởi động lại xe.

Riêng khi đẩy qua Sunray, trong Sunray phải bật *Preferences → Navigation on cluster → Instrument
cluster output*. Tắt mục này thì Sunray vẫn nhận dữ liệu nhưng không vẽ.

## Khi có trục trặc

| Hiện tượng | Cách xử lý |
|---|---|
| Nút thử không lên cluster | Xem mục **Trạng thái**: ít nhất một đường đẩy phải "đã kết nối". Đổi **Đường đẩy** để thử đường còn lại. |
| Nút thử lên, Google Maps không lên | Xem **Nhật ký** (hoặc `adb logcat -s PushCluster`): app ghi nguyên văn thông báo và cách nó hiểu. Dòng đó đủ để chỉnh lại bộ đọc. |
| Cluster chỉ hiện khi bạn rời Google Maps | Bản Google Maps trên xe chỉ đăng thông báo khi chạy nền. App chưa có cách khác để đọc chỉ dẫn. |
| Mũi tên sai hoặc trống | Bấm vào biểu tượng ở **Mũi tên đã gặp** rồi chọn hướng đúng, app sẽ nhớ. |
| Chữ hiện ô vuông | Bật **Bỏ dấu tiếng Việt** (mặc định đã bật). |

Khi không chắc hướng rẽ, app để trống mũi tên và vẫn hiện khoảng cách, tên đường. Vòng xuyến hiện một
mũi tên chung, số lối ra nằm trong phần chữ.

## Cách hoạt động

Google Maps không có cổng dữ liệu cho app khác, nên app đọc thông báo dẫn đường của nó. App không xin
quyền mạng, không gửi gì ra khỏi xe.

```
gmaps/    đọc thông báo → chữ và biểu tượng → NavInfo
nav/      NavInfo, Maneuver: dạng trung gian, không phụ thuộc nguồn hay đích
cluster/  NavInfo → cluster, qua ECARX (EcarxDimSink) hoặc Sunray (SunraySink)
ui/       màn hình trạng thái, thử, tuỳ chọn
```

`cluster/` là phần "đẩy" tách riêng. Muốn thêm nguồn khác, chỉ cần tạo `NavInfo`:

```kotlin
val info = NavInfo(Maneuver.RIGHT, distanceMeters = 200, text = "Lê Lợi")
app.controller.show(info)
app.controller.clear()
```

## Build

Cần JDK 17 trở lên và Android SDK 35.

```
./gradlew assembleRelease
./gradlew testSystemDebugUnitTest testUserDebugUnitTest
```

APK nằm ở `app/build/outputs/apk/system/release` và `app/build/outputs/apk/user/release`. Test chạy
trên máy tính, với ECARX và Sunray giả.

`signing/aosp-platform-test.p12` là khoá mẫu mà AOSP công bố cho mọi người, trùng khoá của firmware
xe; nó không phải bí mật. Cũng vì vậy, ai cũng ký được app cài đè lên app này: chỉ cài APK từ nguồn
bạn tin.

Biểu tượng mũi tên trong `app/src/main/assets/maneuvers` là của Google, giấy phép CC BY 4.0.
