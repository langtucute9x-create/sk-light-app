# SK CarPlay – Tầng 2, lát 1: Khung launcher + dock (bản thiết kế)

Ngày: 2026-12-19. Trạng thái: chờ duyệt.

Tiếp nối: tầng 1 (lõi nối xe) đã chạy trên DHU — bắt tay, chiếu hình H.264, nhận chạm.
Bản này thiết kế **lát đầu tiên của tầng 2**, không chờ xe thật (thử trọn trên DHU).

## 1. Ý định

Thay màn thử (logo + đồng hồ + chấm đỏ) bằng **khung launcher SK thật**: một màn hình nền
mang thương hiệu SK trên xe, có **dock dọc bên trái** gồm 6 đích, và vùng nội dung đổi theo đích
đang chọn. Đây là bộ khung để các lát sau gắn dần nội dung thật (bản đồ, nhạc, SK Light, SK Driver,
giọng nói). Lát này chỉ làm **khung + dock + màn Home + các màn giữ chỗ**.

## 2. Mục tiêu (lát 1)

1. Dock dọc trái 6 đích: Home, Bản đồ, Nhạc, SK Light, SK Driver, Giọng nói. Chạm một ô → chuyển mục,
   ô đang chọn nổi bật.
2. Thanh trên: giờ (24h, giờ điện thoại), ngày, chỉ báo ngày/đêm.
3. Màn **Home**: thương hiệu SK + đồng hồ lớn + trạng thái phiên; là mục mở mặc định.
4. 5 đích còn lại hiện màn **giữ chỗ**: tên mục + "Đang phát triển" + một dòng nói sẽ có gì.
5. Toàn bộ vẽ trong **một cửa sổ Compose** (ràng buộc chạm một cửa sổ); không Dialog/Dropdown/Sheet hệ thống.
6. Chữ/ô to, tương phản cao, bấm được ở tầm tay lái trên 800×480.

## 3. Không làm (lát này)

- Nội dung thật của 5 đích kia (bản đồ, nhạc, đèn SK Light, SK Driver, giọng nói) — các lát sau.
- Kênh cảm biến ngày/đêm từ xe (lát riêng). Lát này ngày/đêm **theo giao diện điện thoại**.
- Bàn phím trong cửa sổ, cuộn danh sách dài, hộp thoại — chưa cần ở lát này.
- Âm thanh, Bluetooth, đa chạm.

## 4. Điều không được xảy ra

- Không đụng mã / bản phát hành SK Light, SK Driver (như tầng 1).
- Không thêm quyền đặc biệt: launcher chỉ vẽ nội dung của chính mình trong màn hình ảo.
- Không phá luồng tầng 1: vẫn chiếu được, mất kết nối vẫn dọn sạch.

## 5. Ràng buộc

- Chạm chỉ tới **một** cửa sổ `CarPresentation`. Mọi thành phần nổi (menu, hộp thoại...) phải tự vẽ
  trong cùng cây Compose đó — lát này tránh luôn, lát sau mới cần.
- Màn xe 800×480 @30fps, 160dpi (lùi từ cấu hình xe đưa); tôn trọng lề/mật độ điểm ảnh xe báo.
- Dùng lại bảng màu đã có: Navy `#0B1220`, thẻ `#151F33`, cam `#FFB020`, chữ phụ `#9AA8C0`, xanh `#3DDC84`.
- Kotlin + Compose, như phần còn lại của app. Phần logic thuần (đích đang chọn, định dạng giờ, ngày/đêm)
  tách khỏi Compose để test trên JVM, theo mẫu `Touch.kt`.

## 6. Các cách đã cân nhắc

1. **Bộ đích tự quản + chuyển mục bằng state trong một cửa sổ Compose** — đã chọn. Một danh sách
   `Destination{id, nhãn, icon, màn}` lái cả dock lẫn vùng nội dung; thêm đích về sau = thêm một mục.
   Chuyển mục bằng một biến `dangChon` (state hoisted). Đơn giản, không thư viện, không rủi ro cửa sổ phụ.
2. **Navigation-Compose** — loại: dock 6 ô cố định không cần ngăn xếp back; thư viện nặng hơn việc cần.
3. **Dock đáy** — loại: màn 800×480 thấp, dock đáy ăn chiều cao nội dung; dock trái hợp hơn (và giống Android Auto).

## 7. Thiết kế

### 7.1 Bố cục (trong `CarPresentation`)

```
┌──────┬─────────────────────────────────────┐
│ [SK] │  09:42   Thứ Sáu 19/12        ☀ Ngày │  thanh trên (cao ~56dp)
│ 🏠  ├─────────────────────────────────────┤
│ 🗺   │                                      │
│ 🎵  │        Màn của đích đang chọn        │  vùng nội dung
│ 💡  │                                      │
│ 🛡   │                                      │
│ 🎙  │                                      │
└──────┴─────────────────────────────────────┘
 dock trái ~96dp, 6 ô dọc đều nhau; ô đang chọn: nền cam mờ + icon/nhãn cam
```

### 7.2 Các khối

| Khối | Việc | Android? |
|---|---|---|
| `Destination` (enum/data) | id, nhãn, icon, có-nội-dung-thật-chưa | Không (test được) |
| `launcherState` thuần | đích đang chọn, định dạng giờ/ngày, ngày/đêm từ cờ | Không (test được) |
| `LauncherScreen` Compose | ghép thanh trên + dock + vùng nội dung | Có |
| `Dock` Compose | cột 6 ô, trạng thái chọn, phát sự kiện chạm | Có |
| `TopBar` Compose | giờ/ngày/ngày-đêm | Có |
| `HomeScreen` Compose | thương hiệu + đồng hồ lớn + trạng thái phiên | Có |
| `PlaceholderScreen` Compose | tên mục + "Đang phát triển" + ghi chú | Có |

Đồng hồ cập nhật mỗi giây bằng `LaunchedEffect` (như màn thử cũ). Trạng thái phiên lấy từ
`SessionStatus` sẵn có (dùng chung với màn điện thoại).

### 7.3 Chạm

`CarPresentation` đã quy đổi toạ độ chạm sang pixel ảo và đẩy vào cây Compose (tầng 1). Lát này
bỏ việc vẽ "chấm đỏ" thử; thay bằng nhận chạm thật của Compose: chạm vào ô dock → đổi `dangChon`.
Ô dock là nút Compose bình thường, nằm trong cùng cửa sổ nên nhận được chạm.

### 7.4 Ngày/đêm (tạm)

Lát này suy ngày/đêm từ **giao diện điện thoại** (uiMode). Hàm thuần `laBanDem(uiMode): Boolean`
để test. Khi có kênh cảm biến (lát sau) chỉ thay nguồn cờ, không đổi UI.

## 8. Để người làm tự quyết

- Chọn icon (vector trong app hay Material Icons), kích thước ô dock chính xác, khoảng cách.
- Nội dung chi tiết màn Home (ngoài đồng hồ + thương hiệu + trạng thái).
- Câu chữ "Đang phát triển" cho từng đích.
- Cấu trúc gói: đặt UI launcher trong `vn.sklight.car.launcher` hay `car/`.

## 9. Cách thử

1. **Test tự động** (JVM): `Destination`, `launcherState` (đích đang chọn, định dạng giờ/ngày, `laBanDem`).
2. **Thử bàn (DHU)**: chiếu lên DHU, chạm chuột vào từng ô dock thấy mục đổi, Home hiện đồng hồ chạy.
3. Không cần xe thật cho lát này.
