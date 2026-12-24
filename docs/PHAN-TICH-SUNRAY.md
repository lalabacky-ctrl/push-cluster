# Sunray đẩy dẫn đường lên cluster như thế nào

Ghi chép kỹ thuật để hiểu và bảo trì Push Cluster. Phân tích trên Sunray Toolkit 1.4.7 (127), gói
`com.dmkcv.sunray`. Tài liệu chỉ mô tả giao diện giữa các app; repo này không chứa mã của Sunray.

Phần từ thư viện ECARX tới cluster, và cách Push Cluster ghi thẳng trên đời xe mới, nằm ở
[IHU689G](CLUSTER-IHU689G.md).

## Vì sao Yandex Maps lên được cluster

Cần đủ hai nửa, và cả hai đều không phải mẹo riêng của Sunray:

1. **Yandex chủ động đưa dữ liệu ra.** Bản Yandex Navi dành cho xe (`ru.yandex.yandexnavi.auto`, từ
   2.3.0) mở một ContentProvider cho app khác đọc hướng rẽ, khoảng cách, tên đường.
2. **Sunray có quyền ghi lên cluster.** Nó chạy với uid hệ thống nên gọi được thư viện ECARX có sẵn
   trong firmware, thư viện này vẽ dẫn đường lên cụm đồng hồ (DIM) và kính lái (HUD).

Google Maps không lên được vì thiếu nửa thứ nhất: nó không có ContentProvider nào tương tự. Nửa thứ
hai dùng lại được nguyên vẹn, và đó là phần Push Cluster làm lại.

```mermaid
flowchart LR
  Y[Yandex Navi Auto<br>ContentProvider] --> R
  G2[2GIS<br>AIDL] --> R
  C[App khác<br>INaviMwService] --> R
  R[Sunray<br>chọn nguồn, chữ chạy] --> E[ECARX AdaptAPI<br>DimInteraction]
  GM[Google Maps<br>thông báo dẫn đường] --> P[Push Cluster]
  P -- IHU689G: ghi thẳng gói --> D
  P -- đầu xe khác, bản user --> C
  P -- đầu xe khác, bản system --> E
  E --> D[Cluster, HUD]
```

## Lấy quyền hệ thống

Manifest của Sunray khai báo `android:sharedUserId="android.uid.system"`. Android chỉ chấp nhận điều
này khi APK ký cùng khoá với firmware. Chứng chỉ của Sunray lại trùng khít khoá `platform` mẫu mà
AOSP công bố, nên Sunray cài được cũng có nghĩa là firmware của xe ký bằng khoá mẫu đó, và ai cũng ký
được app có quyền tương đương. Khớp với điều này, Sunray nhận diện IHU623G qua tên bản firmware
`PQ2A.190405.003.537 test-keys`. Chứng chỉ:

```
SHA-256 c8a2e9bccf597c2fb6dc66bee293fc13f2fc47ec77bc6b2b0d52c11f51192ab8
```

Quyền riêng cho việc này là `ecarx.oem.permission.OPENAPI_NAVI_PERMISSION`.

## Nguồn dữ liệu

**Yandex**, `content://yandex.auto.navi/…`, theo dõi bằng ContentObserver và đọc lại mỗi giây:

| Bảng | Cột |
|---|---|
| `guidance` | `state` (`active` là đang dẫn), `distance_left` (m), `time_left` (giây), `current_road` |
| `maneuver` | `action`, `distance` (m), `next_road_name` |
| `direction_signs` | `kind` (`road`, `exit`, `toponym`), `text` |
| `speed_camera` | `camera_id`, `distance`, `speed_limit` (m/s), `tolerance_exceeded` |

**2GIS**, dịch vụ AIDL `ru.dublgis.api.IDashboardInformationService`, trả JSON.

Khi có nhiều nguồn cùng lúc, thứ tự ưu tiên là app khác, rồi 2GIS, rồi Yandex.

## Đẩy lên cluster qua ECARX

Lớp nằm trong `com.ecarx.xui.adaptapi`, có sẵn trong firmware và không có trong Android SDK, nên gọi
bằng reflection. Kết nối:

1. `diminteraction.DimInteraction.create(Context)`
2. Nếu là `binder.IConnectable`: `registerConnectWatcher(…)` rồi `connect()`
3. `getNaviInteraction()`

Trình tự lệnh dưới đây ghi được khi chạy Sunray thật với một ECARX giả, đầu vào là Yandex báo "rẽ
phải sau 200 m, còn 3,4 km, 12 phút":

```
// bắt đầu dẫn đường
notifyNavigationStatus(2)

// mỗi khi có gì đổi, kể cả khi chữ chạy sang ký tự kế tiếp
updateNavigationInfo(status=2, turn=103, 200 m, còn 3400 m, 720 s, "■ Le L")
updateDriveDirection(0)

// kết thúc
updateNavigationInfo(status=0, turn=0, 0 m, còn 0 m, 0 s, "")
notifyTurnByTurnStopped()
notifyNavigationStatus(0)
updateAddresses(3, [])
```

`updateNavigationInfo` nhận một đối tượng cài đặt `INaviInteraction$INavigationInfo`:

| Hàm | Kiểu | Ý nghĩa |
|---|---|---|
| `getNavigationStatus` | int | 2 đang dẫn, 0 không |
| `getNavigationTurnId` | int | mã mũi tên, −1 nếu chưa có |
| `getDistanceToNextGuidancePoint` | long | mét tới điểm rẽ |
| `getDistanceToDestination` | long | mét tới đích, nhỏ nhất là 1 |
| `getETA` | long | số giây **còn lại**, không phải giờ đến |
| `getNextGuidancePointName` | String | chữ trên cluster, để trống thì gửi một dấu cách |
| `getLaneInfo` | mảng | mảng rỗng |
| còn lại | | 0 hoặc null |

### Mã mũi tên

| Mã | Hướng | Mã | Hướng |
|---|---|---|---|
| 102 | trái | 108 | quay đầu trái |
| 103 | phải | 109 | thẳng |
| 104 | chếch trái, nhánh trái, lối ra trái | 112 | vào hoặc ra vòng xuyến |
| 105 | chếch phải, nhánh phải, lối ra phải | 115 | đến nơi |
| 106 | ngoặt trái | 119 | quay đầu phải |
| 107 | ngoặt phải | | |

Bảng của Sunray còn có những mã nó không dùng tới: 110, 114, 116, 118 và nhiều mã trong khoảng
141–214. Theo thứ tự xếp, có vẻ một phần trong đó là vòng xuyến kèm hướng ra: 141 trái, 142 phải,
143 thẳng, 185 chếch trái, 186 ngoặt trái, 187 chếch phải, 188 ngoặt phải. Đây là **suy đoán**. Thư
viện của IHU689G cho biết chắc hơn về một nhóm mã khác: 121–130 là lối ra thứ 1–10 của vòng xuyến.

### Khác nhau giữa các đời đầu xe

| `ro.product.vendor.model` | Ô chữ | HUD |
|---|---|---|
| IHU623G | 6 ký tự | có (khi `Build.MODEL` cũng là IHU623G) |
| IHU624G và máy không rõ đời | 6 ký tự | không |
| IHU628G, IHU634G | 13 ký tự | không |

Chữ dài hơn ô thì chạy, mỗi nhịp 500 ms một ký tự, hết vòng nghỉ 15 nhịp. IHU623G và IHU624G có thêm lựa chọn
gửi cả câu, tối đa 31 ký tự.

Sunray 1.4.7 chưa biết IHU689G, nên coi nó là máy không rõ đời. Push Cluster thì ghi thẳng gói dữ liệu
trên đời xe này. Với những máy không rõ đời khác, Push Cluster gửi thêm hai thứ mà Sunray không gửi,
phòng khi cluster cần đến: ba lệnh HUD dưới đây, và `notifyTurnByTurnStarted()` nếu firmware có. Ngoài
ra Push Cluster gửi lại khung hiện tại đều đặn dù không có gì đổi, còn Sunray chỉ gửi khi có thay đổi.

HUD dùng ba lệnh riêng: `updateTurnByTurnArrow(int)` (0 là không có mũi tên),
`updateDistanceToNextGuidancePoint(int)`, `updateNextGuidancePointName(String)`. Nếu
`util.PlatformFeature.isHudSupportUTF8()` không trả về `true` thì chữ phải mã hoá GBK rồi đọc lại
từng byte theo ISO-8859-1. GBK không có đủ chữ tiếng Việt, nên Push Cluster luôn bỏ dấu trong trường
hợp này.

## Cổng cho app khác: `INaviMwService`

`com.dmkcv.sunray.navi.service.NaviService` mở cho mọi app, không đòi quyền. Bind với action
`com.dmkcv.sunray.navi.CLIENT`; descriptor là `com.dmkcv.sunray.navi.INaviMwService`.

**Giao dịch 1, đẩy.** Ghi `int 1` (có đối tượng), sau đó đúng thứ tự:

| # | Kiểu | Nội dung |
|---|---|---|
| 1 | String | tên nguồn, bắt buộc |
| 2 | int | thời hạn hiệu lực (ms); ≤ 0 là 5000 |
| 3 | int | mã mũi tên; −1 thì tra theo trường 4 |
| 4 | String | tên thao tác kiểu Yandex, hoặc null |
| 5 | int | Sunray luôn đặt 1 |
| 6 | int | mét tới điểm rẽ |
| 7 | int | mét tới đích |
| 8 | int | giây còn lại |
| 9 | String | đường đang đi |
| 10 | String | đường kế tiếp, hiện với dấu `■` |
| 11–13 | String | biển chỉ đường: số hiệu, lối ra, địa danh, hiện với dấu `★` |

Trả về int: 1 là đã nhận, 0 là gói hỏng. **Nhận không có nghĩa là hiện:** nếu mục *Instrument cluster
output* của Sunray đang tắt, nó vẫn trả 1 mà không vẽ gì.

**Giao dịch 2, xoá.** Ghi String tên nguồn.

Mục *Preferences → Navigation on cluster → Instrument cluster output* (tiếng Nga: *Вывод на приборку*)
mặc định tắt, và chỉ bật được khi máy có Yandex Navi Auto hoặc bản 2GIS hỗ trợ cluster.

## Phần cấu hình cluster

Sunray còn có trang *Instrument cluster* để đọc, ghi cấu hình cluster (DID F110) và nạp firmware cho
cluster. Trang này chỉ hiện trên IHU624G, và các tệp tham số đi kèm không có mục nào về dẫn đường.
Push Cluster không làm những việc này.

## Đã kiểm chứng tới đâu

Sunray thật được chạy trên máy ảo Android 9 bị cắt mạng, với Yandex giả và ECARX giả ghi lại mọi
lệnh. Nhờ đó đã xác nhận: trình tự lệnh, đủ 11 mã mũi tên ở bảng trên và mã −1, giao thức hai giao
dịch, việc nối lại khi Sunray khởi động lại, và hành vi khi công tắc tắt.

Trên một xe thật có đầu IHU689G, Push Cluster 1.0 nối được cả ECARX lẫn Sunray và không lệnh nào báo
lỗi, nhưng cluster không hiện gì. Lần thử đó chưa nói được gì về Sunray, vì không rõ *Instrument cluster
output* có đang bật không. Sunray đi qua cùng thư viện ECARX, nên trên xe này nó cũng chỉ tới được
cluster bằng gói mà Push Cluster nay tự gửi; nghi vấn còn lại nằm ở cấu hình cluster, xem
[IHU689G](CLUSTER-IHU689G.md#vì-sao-cluster-có-thể-vẫn-không-vẽ).

Chưa kiểm chứng được nếu không có xe: hình thật cluster vẽ cho từng mã, font tiếng Việt của cluster,
HUD, và 2GIS.
