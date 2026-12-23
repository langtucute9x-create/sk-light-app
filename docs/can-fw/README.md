# Phát hành firmware CAN cho tính năng "Có firmware mới"

App SK Light (từ 1.4.254) đọc tệp `fw.json` ở GitHub Release thẻ **`can-fw`** của kho này:

```
https://github.com/langtucute9x-create/sk-light-app/releases/download/can-fw/fw.json
```

Khi nối hộp, app so **Mã CAN hộp báo** với từng mục trong `fw.json`. Có bản hợp thì hiện thanh hồng
"Có firmware CAN mới…". Người dùng bấm vào thì app tải `.upg`, kiểm tra sha256 rồi mở trang **Nâng cấp phần mềm**
với tệp đã nạp sẵn. Người dùng vẫn phải tự bấm **Bắt đầu nâng cấp**, và vẫn qua đủ các bước hỏi lại như cũ.

Thẻ `can-fw` tách riêng khỏi `sk-light-latest`, vì GitHub Actions xoá rồi tạo lại `sk-light-latest` mỗi lần dựng APK.

> Kho đang công khai: ai có link đều tải được tệp `.upg`. Muốn giữ kín thì đặt `.upg` ở chỗ khác và ghi link đó vào `url`.

## Các trường của một mục

| Trường | Bắt buộc | Ý nghĩa |
|---|---|---|
| `id` | có | Tên ngắn, không dấu. App lưu tệp với tên `<id>.upg` |
| `name` | có | Tên hiện cho người dùng, ví dụ `MG5 v5u2` |
| `build` | có | Số bản dựng, **luôn tăng** (số lớn hơn = mới hơn). Firmware không đổi tên phiên bản, nên app so bằng số này |
| `gen` | không | Số đời firmware SK tự báo qua Bluetooth (v5w = 1 … v6a = 5, v6b = 6). Từ app 1.4.263: hộp báo đời bằng hoặc lớn hơn thì app coi là đã có bản này, không mời nạp. Không ghi thì app đọc từ chữ cuối của `name` (`MG5 v6b` → 6). Bản dựng lại cùng tên đời muốn được mời thì phải lên đời mới |
| `model` | có | Mã CAN hộp báo (trang Nâng cấp phần mềm, dòng "Mã CAN") |
| `match` | không | `exact` (mặc định): khớp nguyên chuỗi. `prefix`: Mã CAN bắt đầu bằng `model` |
| `sk` | không | `true`: chỉ báo cho hộp đang chạy firmware SK (trả lời 9C có dấu 0x4D). Firmware SK tự làm thì **luôn để true** để hộp nguyên bản không bị báo |
| `notes` | không | Ghi chú thay đổi, hiện trong hộp thoại |
| `url` | có | Link `https://` tới tệp `.upg` |
| `sha256` | có | Mã kiểm tra của `.upg` (64 ký tự). Sai mã thì app không nạp |
| `size` | không | Số byte, chỉ để hiện tiến độ tải |
| `minApp` | không | versionCode SK Light tối thiểu. App cũ hơn thì không báo |

Mục thiếu trường bắt buộc, `url` không phải https, hoặc `sha256` không đủ 64 ký tự thì app bỏ qua.

**Hộp nhận cả tệp sai dòng.** `model` là lớp bảo vệ duy nhất, nên ghi đúng và đủ dài. Đừng dùng tiền tố ngắn kiểu `N12`.

## App biết hộp đang chạy bản nào bằng cách nào

- Mỗi hộp (theo MAC) app nhớ một số bản dựng. Nạp xong, nếu tệp vừa nạp trùng sha256 với một mục trong `fw.json`
  (dù tải từ máy chủ hay tự chọn tệp) thì app ghi lại `build` của mục đó.
- Hộp nạp ở nơi khác (máy tính, xưởng) thì app chưa biết bản, nên vẫn báo. Người dùng bấm **"Hộp đã có bản này"**
  để tắt thông báo, hoặc **"Bỏ qua bản này"**.
- Từ app 1.4.263: firmware SK từ v5w tự báo số đời qua Bluetooth, app so với `gen` của mục nên hộp nạp ở nơi khác
  cũng không bị mời nạp lại bản đang chạy. Hộp đời cũ hơn (không báo số đời) thì vẫn theo cách nhớ ở trên.

## Các bước phát hành

1. Lấy sha256 và kích thước tệp:

   ```powershell
   (Get-FileHash .\mg5-v5u2.upg -Algorithm SHA256).Hash.ToLower(); (Get-Item .\mg5-v5u2.upg).Length
   ```

2. Thêm hoặc sửa mục trong `fw.json` (mẫu ở thư mục này), tăng `build`.
3. Tải lên (lần đầu thì tạo thẻ):

   ```powershell
   gh release create can-fw --title "Firmware CAN" --notes "Firmware CAN cho SK Light" --prerelease
   ```

   ```powershell
   gh release upload can-fw .\mg5-v5u2.upg .\fw.json --clobber
   ```

4. Trong app: Cài đặt → Lắp đặt → Nâng cấp phần mềm → **Kiểm tra firmware mới** để thử. App tự hỏi lại máy chủ
   tối đa 6 giờ một lần.

Phát hành từng đợt: đưa bản mới lên hộp bàn thử và xe thợ trước, ổn rồi mới thêm vào `fw.json`.
