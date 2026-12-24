# IHU689G: đưa mũi tên và khoảng cách lên cluster

Ghi chép về đầu xe IHU689G (Android 9, Flyme Auto, nền ECARX), rút ra từ phần mềm của chính một chiếc
xe dùng đầu này. Tài liệu chỉ mô tả cách các phần nói chuyện với nhau; repo không chứa tệp hay mã nào
của hãng xe.

## Trả lời ngắn

| Câu hỏi | Trả lời |
|---|---|
| Mũi tên và số mét tới cluster bằng đường nào? | Cùng nằm trong **một gói**, ghi vào tín hiệu `MCU_CAN_PRIVATE` (0x2170A047) của dịch vụ xe. |
| `INaviInteraction` có dùng được không? | Được, và rốt cuộc nó cũng gửi đúng gói đó. App tự dựng gói nên không cần tới nó, chỉ giữ làm đường dự phòng. |
| `IP_NAVI_*` có dùng được không? | Không. Ghi vào không báo lỗi, nhưng tầng dưới không chuyển đi đâu cả. |
| App cần quyền gì? | Để ghi lên cluster: **không cần quyền nào**. Để biết Google Maps đang chỉ gì: quyền đọc thông báo. |
| Chữ ký hệ thống để làm gì? | Để app tự cấp quyền đọc thông báo, khoá nút Buộc dừng và dùng được đường dự phòng. |
| Cluster có chắc chắn vẽ không? | **Chưa chắc**, xem [phần dưới](#vì-sao-cluster-có-thể-vẫn-không-vẽ). |

## Đường đi của dữ liệu

```mermaid
flowchart LR
  GM[Google Maps<br>thông báo dẫn đường] --> A[Push Cluster<br>tự dựng gói]
  A -- MCU_CAN_PRIVATE --> CS[Dịch vụ xe<br>com.android.car]
  AD[Thư viện ECARX<br>INaviInteraction] -- MCU_CAN_PRIVATE --> CS
  CS --> H[Vehicle HAL] --> M[Bộ điều khiển<br>của đầu xe] -- CAN riêng --> D[Cluster]
  CS -- IP_NAVI_* --> X[bị bỏ qua]
```

Dịch vụ xe chuyển nguyên từng byte của gói, không đọc và không sửa. Trên danh nghĩa, tín hiệu này cần
quyền `android.car.permission.CAR_VENDOR_EXTENSION` (chỉ cấp cho app của hãng), nhưng dịch vụ xe trên
máy này không kiểm tra. Vì vậy app thường cũng ghi được:

```kotlin
val properties = car.getCarManager("property") as CarPropertyManager
properties.setProperty(ByteArray::class.java, 0x2170A047, 0, packet)
```

`android.car` có sẵn trên xe nhưng không có trong Android SDK, nên app gọi nó bằng reflection
(`CarLink`).

## Gói dữ liệu

Byte đầu là loại gói, hai byte sau là độ dài phần còn lại (byte thấp trước), rồi tới các khung CAN dài
8 byte. App dùng ba loại:

| Loại | Nội dung |
|---|---|
| 3 | chỉ dẫn: mũi tên, khoảng cách, tên đường |
| 14 | tình trạng: bắt đầu (cờ 8), kết thúc (cờ 4), nghỉ (0) |
| 1 | tên bài hát và ca sĩ |

Khung đầu của gói loại 3, tính từ bit cao nhất:

| Số bit | Nội dung |
|---|---|
| 4 | số thứ tự khung, luôn là 0 |
| 1 | 1 là đang dẫn đường |
| 6 | số thứ tự hình mũi tên, 0 là không vẽ |
| 1 + 16 | quãng đường tới đích: đơn vị (1 là mét, 0 là km), rồi giá trị nhân 10 |
| 1 + 14 | khoảng cách tới điểm rẽ, cách ghi như trên |
| 13 | số phút còn lại; quá 5 ngày thì là số giờ |
| 5 | số ký tự của tên đường, tối đa 31 |
| 3 | cờ kết thúc |

Tên đường nằm ở các khung sau, mã UTF-16LE. Byte đầu mỗi khung là số thứ tự khung nhân 16. Hết chữ thì
tới một byte tổng kiểm tra, rồi lấp số 0 cho tròn khung.

Trình tự một chuyến đi: gói 14 "bắt đầu", rồi gói 3 mỗi khi có gì đổi. Lúc hết dẫn đường: gói 14 "kết
thúc", hai gói 3 "đã xong", gói 14 "nghỉ". App gửi lại gói 3 mỗi giây dù không có gì đổi, và để mọi
gói cách nhau ít nhất 100 ms.

### Hình mũi tên

Thư viện của xe dịch mã rẽ ECARX sang số hình của cluster, và dịch cũng mã đó sang một hướng có tên cho
kính lái. Ghép hai bảng lại thì biết nghĩa của phần lớn các hình:

| Mã rẽ | Hình | Hướng | Mã rẽ | Hình | Hướng |
|---|---|---|---|---|---|
| 102 | 2 | trái | 109 | 9 | thẳng |
| 103 | 3 | phải | 110 | 10 | điểm dừng giữa đường |
| 104 | 4 | chếch trái | 111, 112 | 35, 36 | vào, ra vòng xuyến |
| 105 | 5 | chếch phải | 113, 114 | 21, 22 | trạm dừng nghỉ, trạm thu phí |
| 106 | 6 | ngoặt trái | 115, 116 | 23, 24 | đến nơi, hầm |
| 107 | 7 | ngoặt phải | 119 | 39 | quay đầu phải |
| 108 | 8 | quay đầu trái | **121–130** | **11–20** | **vòng xuyến, lối ra 1–10** |

Các mã 117, 118 là vòng xuyến ở nước đi bên trái. Chưa rõ nghĩa của các mã 120, 131–146 và 184–188, nên
app không dùng. Cluster vẽ đúng như bảng này hay không thì cũng phải nhìn trên xe mới biết.

## Đọc Google Maps

Đọc mã của bốn bản Google Maps (10.43, 11.71, 11.129 và 25.36, tức là từ 2020 tới 2025) thì thấy trên
Android 9 chúng ghi thông báo dẫn đường theo cùng một kiểu:

| Chỗ trong thông báo | Nội dung |
|---|---|
| Tiêu đề | khoảng cách tới điểm rẽ |
| Nội dung | tên đường sắp vào; bước không có tên đường thì ghi cả câu chỉ dẫn |
| Dòng phụ | thời gian còn lại · quãng đường còn lại · giờ đến |
| Hình lớn | mũi tên trắng trên nền trong suốt |

- Thông báo được cập nhật **cả khi Google Maps đang mở toàn màn hình**, nên không cần thu nhỏ nó.
- Nhiều bước chỉ có tên đường, nên hướng rẽ phải đọc từ hình. App so hình với bộ mẫu của mình. Thử với mọi
  mũi tên của các bản từ 9.77 tới 25.36, tám cỡ: 736 lượt đều đúng, 320 lượt vòng xuyến đúng cả hướng ra.
- Mất định vị thì tiêu đề trống, hình mũi tên vẫn còn. Lúc đó app chỉ đưa dòng chữ lên, vì cluster không có
  cách ghi "không rõ khoảng cách".
- Hết chuyến mà vẫn chạy tiếp không có điểm đến thì Google Maps dùng lại đúng thông báo đó, chỉ còn tên đường
  đang đi ở tiêu đề. App coi như đã hết dẫn đường và xoá cluster.

Phần này rút ra từ mã. Trên máy ảo, Google Maps 25.36 mở được bản đồ nhưng không tính được đường, nên chưa
xem được một chuyến đi thật từ đầu tới cuối.

## Tín hiệu app không ghi

| Tín hiệu | Lý do |
|---|---|
| `IP_NAVI_TAG_NUM`, `IP_NAVI_DISTANCE`, `IP_NAVI_COMPASS`, `IP_NAVI_LANE`, `IP_NAVI_BACKGROUND`, `IP_DISPLAY_MODE`, `MMI_TEXT_NAVI_DATAFRAME` | Có tên trong danh sách nhưng không được gửi ra dây. |
| `IP_NAVI_STATE` | Đi chung khung CAN với giới hạn tốc độ. |
| `MMI_NAVSYNCDISPLAY` | Ghi vào đúng ô giới hạn tốc độ. |
| `AP_NAVI_*` | Có thể tới hệ thống hỗ trợ lái. |

Ba hàng cuối không phải là "chưa thử": **đừng ghi chúng**, kể cả khi xe đang đỗ.

Khi đi qua thư viện ECARX, ngoài gói mũi tên, thư viện còn tự ghi 22 tín hiệu dẫn đường khác, trong đó
16 tín hiệu ra tới CAN chung của xe (khoảng cách, giờ đến, hướng đi…). Đó là những gì bản đồ của hãng
vẫn gửi. Đường ghi thẳng của app chỉ đụng tới một tín hiệu là `MCU_CAN_PRIVATE`.

## Vì sao cluster có thể vẫn không vẽ

Bản 1.0 nối được, không lệnh nào báo lỗi, mà cluster không hiện gì. Soi phần mềm đầu xe thì thấy thư viện
ECARX đã đổi lệnh của bản đó thành đúng loại gói ở trên, nên nghi vấn chuyển sang phía cluster:

- **Cấu hình xe.** Bộ điều khiển giữ một bảng trang bị. Cả sáu cấu hình có sẵn trong phần mềm đều ghi
  "cluster không hiện dẫn đường". Hai cấu hình của bản trang bị thấp còn ghi "cluster không nối đường
  riêng", nghĩa là có thể không nhận được cả tên bài hát. Phía Android đọc bảng này rồi không dùng, còn
  cluster có tuân theo hay không thì chưa ai kiểm chứng.
- **Cluster không có trang dẫn đường.** Bộ hình của cluster dùng cho đời xe này có gần một trăm biểu
  tượng mũi tên cỡ 40 × 40 điểm nhưng không có trang bản đồ. Nếu có hiện thì là một mũi tên nhỏ, không
  phải cả một trang.

App chỉ đọc bảng trang bị để báo cho bạn biết, không bao giờ sửa. Với Coolray đời cũ, thợ đã bật được
phần dẫn đường bằng máy chẩn đoán ([tiếng Nga](https://qttc.github.io/pages/cluster-navigation/)); chưa
thấy ai công bố cách làm cho đời dùng IHU689G.

## Chỗ tên bài hát

Cluster hiện tên bài hát nhờ gói loại 1, đi trên cùng đường dữ liệu. App viết "← 200 m Re trai" vào chỗ
tên bài và tên đường vào chỗ ca sĩ, tối đa 2 giây một lần. Hết dẫn đường thì trả lại tên bài đang phát.
Dự án [Drive Assist](https://github.com/SuspiciousRepair/drive_assist) đã đưa chữ lên cluster của Geely
EX2 (IHU629G) bằng cách này. Muốn thấy thì phải đang phát nhạc và cluster đang ở trang ♪.

Mặc định app gửi cả hai: mũi tên và tên bài hát. Trang **Dò cluster** giúp chốt thứ nào hiện được.

Trên một xe IHU689G thật, đây là đường đã hiện được: khi Google Maps dẫn đường, cluster hiển thị số mét,
hướng rẽ và tên đường ngay ở thẻ nhạc. Font cluster thiếu các mũi tên chéo (hiện thành "*"), nên ở chế độ
bỏ dấu app bỏ ký hiệu mũi tên, chỉ để lại chữ.

## Mọi cách đẩy đã xét

| Cách | Trên IHU689G |
|---|---|
| Ghi thẳng gói mũi tên | **mặc định**, kiểu 9 |
| Ghi thẳng vào chỗ tên bài hát | **mặc định**, kiểu 8 |
| Thư viện ECARX: gói gộp, lệnh rời, trọn phiên | dự phòng, kiểu 1–3 |
| Nhờ Sunray | dự phòng, kiểu 6; phải bật *Instrument cluster output* trong Sunray |
| Thư viện riêng của Geely (`GlyDimInteraction`) | không thấy trong phần mềm của xe |
| Bản tin của AMap | xe chỉ lấy từ đó tin vào hầm, tính lại đường và loại điểm đến, không lấy mũi tên; từng chạy trên Coolray đời cũ |
| Vẽ lên màn hình phụ của Android | xe này không có màn hình phụ nào nối với cluster |
| `IP_NAVI_*`, `MMI_TEXT_NAVI_DATAFRAME` | không ra tới dây |
| Dịch vụ cluster của Android Automotive | trỏ tới app mẫu của Android, vẽ lên màn hình phụ nên cũng không tới cluster |
| Dòng tên người gọi Bluetooth | có thể làm được nhưng dễ nhầm với cuộc gọi thật, nên không làm |
| Thợ sửa cấu hình cluster | ngoài phạm vi của app |
| Lắp thiết bị phát CAN | rủi ro cho các hệ thống khác của xe, không nên |

## Chạy như một thành phần của xe

Mục **Luôn chạy** (mặc định bật) gồm nhiều lớp, vì không lớp nào đủ một mình:

| Lớp | Tác dụng |
|---|---|
| Dịch vụ nền trước | không bị dọn khi thiếu bộ nhớ hay khi vuốt bỏ; app cũng không có trong danh sách app gần đây |
| Dịch vụ đọc thông báo | do Android giữ: app bị tắt thì vài giây sau được dựng lại |
| Lịch gọi dậy 15 phút một lần | dựng app dậy nếu hai lớp trên đều hỏng |
| Quản trị thiết bị (bản `system`) | Cài đặt khoá nút **Buộc dừng** và không cho gỡ, tới khi bạn tắt mục **Luôn chạy** |
| Nhận tin xe vừa mở | mở lại phiên trên cluster khi đang dẫn đường dở |

Đầu xe có bộ lọc riêng: app ngoài danh sách của hãng không nhận được tin "máy vừa khởi động" và dễ bị
tắt khi thiếu bộ nhớ. Bộ lọc đó cho qua lời gọi từ chính Android, nên hai lớp giữa vẫn dựng được app.

## Đã thử những gì

Trên máy ảo Android 9 mang tên máy IHU689G, dùng thư viện xe thật và một dịch vụ xe giả ghi lại mọi gói:

| Tình huống | Kết quả |
|---|---|
| So gói của app với gói do thư viện thật dựng ra, hàng chục nghìn mẫu ngẫu nhiên | trùng từng byte |
| Chuyến đi trọn vẹn: rẽ, vòng xuyến, đi lạc, mất định vị, đến nơi | đúng, hết thì xoá sạch |
| Mở máy, không đụng vào app | mũi tên lên sau khoảng 35 giây trên máy ảo |
| Mở máy khi tin "vừa khởi động" bị chặn | vẫn tự chạy |
| App bị buộc dừng hoặc bị diệt giữa chừng, cả hai bản | sống lại sau 1–2 giây, mũi tên trở lại chậm nhất sau khoảng 8 giây |
| Hãng xe báo "đầu xe vừa mở" khi đang dẫn đường dở | đóng phiên cũ, vẽ lại từ đầu |
| Dịch vụ xe chết rồi sống lại | nối lại sau 3–5 giây |
| Dịch vụ xe chậm | không dồn gói cũ, luôn là số mét mới nhất |
| Google Maps bị đóng, bị tắt thông báo, bị thu quyền | cluster được xoá; app báo lý do hoặc tự xin lại quyền |
| Nâng cấp từ 1.0, gỡ rồi cài lại | chạy tiếp, không cần mở app |
| Dẫn đường liên tục 12 phút, 70 chặng | bộ nhớ đứng yên quanh 31 MB, không treo, không văng |

**Trên xe thật:** một xe IHU689G đã hiện được chỉ dẫn qua đường *ô tên bài hát* khi dẫn đường bằng Google
Maps, đúng như máy ảo. Báo cáo của xe xác nhận "cluster nối đường riêng: có" và "cluster hiện dẫn đường:
không", khớp với bảng cấu hình ở trên: cluster nhận được chữ nhưng không có trang mũi tên riêng. Đường ghi
thẳng gói mũi tên và HUD thì chưa có xe nào xác nhận vẽ được.
