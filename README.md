# SK CarPlay

SK CarPlay tầng 1 (lõi nối xe): app Android độc lập, gói `vn.sklight.car`, nhánh `sk-carplay`.

Build qua GitHub Actions (`.github/workflows/build.yml`), ra `sk-carplay.apk`.

Đây là phần mềm độc lập, không liên kết với Apple CarPlay hay Google Android Auto. Tên "SK CarPlay" chỉ là tên tạm.

## Thử bàn với Google DHU (build type `bench`)

Chỉ bản `bench` có `TcpTransport` (mã nguồn ở `app/src/bench`); `debug`/`release` không có cổng TCP.

1. `gradle assembleBench`, cài `app-bench.apk` (gói `vn.sklight.car.bench`, cài song song với bản thật).
2. Mở app, bấm "Thử bàn (DHU)" để trống địa chỉ: điện thoại nghe cổng TCP 5277.
3. Trên máy tính: `adb forward tcp:5277 tcp:5277`, rồi chạy `desktop-head-unit` (DHU) kết nối tới cổng 5277.
   Hoặc nhập địa chỉ máy chạy trình giả đầu xe vào ô "Địa chỉ máy" để điện thoại chủ động nối tới `host:5277`.
4. Nhật ký phiên hiện ngay trên màn hình app.
