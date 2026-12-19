# SK CarPlay Tầng 2 Lát 1 — Khung launcher + dock: Kế hoạch thực thi

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Thay màn thử trên xe bằng khung launcher SK: dock dọc trái 6 đích, thanh trên (giờ/ngày/ngày-đêm), màn Home và 5 màn giữ chỗ — vẽ trong một cửa sổ Compose, chạm được.

**Architecture:** Logic thuần (đích, định dạng giờ/ngày, ngày/đêm) tách khỏi Compose để test JVM như `Touch.kt`. UI là `LauncherScreen` Compose đặt trong `CarPresentation` (màn hình ảo). Chạm từ xe được bơm thành `MotionEvent` thật vào cây Compose để nút dock bấm được, thay cho việc vẽ chấm đỏ của tầng 1.

**Tech Stack:** Kotlin, Jetpack Compose, JUnit (test JVM). Không thêm thư viện.

**Spec:** D:\repo github\app sk\wt-sk-carplay\docs\superpowers\specs\2026-12-19-sk-carplay-tang2-launcher-design.md

## Global Constraints

- Chạm chỉ tới **một** cửa sổ `CarPresentation`; không dùng Dialog/Dropdown/Sheet hệ thống.
- Bảng màu: Navy `#0xFF0B1220`, thẻ `#0xFF151F33`, cam `#0xFFFFB020`, chữ phụ `#0xFF9AA8C0`, xanh `#0xFF3DDC84`.
- Màn xe mặc định 800×480, 160dpi; layout phải co giãn theo `VideoCfg` (không hằng số pixel).
- Kotlin + Compose như phần còn lại; logic thuần tách riêng để test JVM.
- Không đụng mã SK Light / SK Driver; không thêm quyền; không phá luồng chiếu/dọn dẹp của tầng 1.
- Giờ 24h, theo giờ điện thoại. Nhãn tiếng Việt.

## Review Focus

- Giờ/ngày qua nửa đêm và theo múi giờ: `dinhDangGio`/`dinhDangNgay` nhận đúng `ZoneId`, không lệch ngày → test ở Task 1.
- `uiMode` = UI_MODE_NIGHT_UNDEFINED (không xác định): coi là **ban ngày**, không ném lỗi → test ở Task 1.
- Chạm vào vùng nội dung (ngoài dock): **không** đổi mục → chỉ ô dock `clickable`; kiểm trên DHU ở Task 3.
- Kéo (ACTION_MOVE) bắt đầu trên ô dock rồi ra ngoài: không bấm nhầm → Compose tự huỷ; kiểm trên DHU ở Task 3.
- `VideoCfg` khác 800×480 (ví dụ 1280×720): layout co giãn không vỡ, dock vẫn đủ 6 ô → kiểm trên DHU ở Task 3 (đổi cấu hình xe trong DHU nếu có; nếu không, ghi là chưa phủ).

---

### Task 1: Logic launcher thuần (`core/Launcher.kt`)

**Files:**
- Create: `app/src/main/java/vn/sklight/car/core/Launcher.kt`
- Test: `app/src/test/java/vn/sklight/car/core/LauncherTest.kt`

**Interfaces:**
- Produces:
  - `enum class Destination(val nhan: String, val coNoiDung: Boolean)` với đúng 6 giá trị theo thứ tự:
    `HOME("Trang chủ", true)`, `BAN_DO("Bản đồ", false)`, `NHAC("Nhạc", false)`,
    `SK_LIGHT("SK Light", false)`, `SK_DRIVER("SK Driver", false)`, `GIONG_NOI("Giọng nói", false)`.
  - `fun dinhDangGio(epochMs: Long, zone: java.time.ZoneId): String` → "HH:mm" (24h, hai chữ số).
  - `fun dinhDangNgay(epochMs: Long, zone: ZoneId): String` → ví dụ "Thứ Sáu 19/12" (thứ tiếng Việt: Thứ Hai..Thứ Bảy, Chủ nhật; ngày/tháng không đệm 0 bắt buộc nhưng nhất quán theo test).
  - `fun laBanDem(uiMode: Int): Boolean` → true khi `uiMode and Configuration.UI_MODE_NIGHT_MASK == UI_MODE_NIGHT_YES`, ngược lại false (kể cả UNDEFINED).

- [ ] **Step 1: Viết test thất bại** trong `LauncherTest.kt`:

```kotlin
private val VN = ZoneId.of("Asia/Ho_Chi_Minh")
private fun mocVN(y:Int,mo:Int,d:Int,h:Int,mi:Int) =
    ZonedDateTime.of(y,mo,d,h,mi,0,0,VN).toInstant().toEpochMilli()

@Test fun destination_co_6_dich_dung_thu_tu() {
    assertEquals(6, Destination.values().size)
    assertEquals(listOf("Trang chủ","Bản đồ","Nhạc","SK Light","SK Driver","Giọng nói"),
        Destination.values().map { it.nhan })
    assertEquals(listOf(true,false,false,false,false,false),
        Destination.values().map { it.coNoiDung })
}
@Test fun dinh_dang_gio_24h() {
    assertEquals("09:42", dinhDangGio(mocVN(2026,12,19,9,42), VN))
    assertEquals("23:05", dinhDangGio(mocVN(2026,12,19,23,5), VN))
}
@Test fun dinh_dang_ngay_qua_nua_dem_khong_lech() {
    // 00:30 giờ VN ngày 20/12 phải ra ngày VN, không phải ngày UTC hôm trước
    assertEquals("Thứ Bảy 20/12", dinhDangNgay(mocVN(2026,12,20,0,30), VN))
}
@Test fun la_ban_dem() {
    assertTrue(laBanDem(Configuration.UI_MODE_NIGHT_YES))
    assertFalse(laBanDem(Configuration.UI_MODE_NIGHT_NO))
    assertFalse(laBanDem(Configuration.UI_MODE_NIGHT_UNDEFINED))
}
```

- [ ] **Step 2: Chạy test, xác nhận THẤT BẠI** — `gradle --no-daemon testReleaseUnitTest` (hàm chưa tồn tại).
- [ ] **Step 3: Viết `Launcher.kt`** đủ các ký hiệu ở Interfaces. Định dạng giờ/ngày bằng `java.time` với `zone`; thứ tiếng Việt bằng bảng tra `DayOfWeek` → tên.
- [ ] **Step 4: Chạy test, xác nhận ĐẠT** — `testReleaseUnitTest` và `testBenchUnitTest` đều xanh.
- [ ] **Step 5: Commit** — `git add app/src/main/java/vn/sklight/car/core/Launcher.kt app/src/test/java/vn/sklight/car/core/LauncherTest.kt && git commit -m "Tang2: logic launcher thuan (Destination, dinh dang gio/ngay, ngay/dem)"`

---

### Task 2: UI launcher Compose (`car/LauncherScreen.kt`)

**Files:**
- Create: `app/src/main/java/vn/sklight/car/car/LauncherScreen.kt`

**Interfaces:**
- Consumes: `Destination`, `dinhDangGio`, `dinhDangNgay` (Task 1); `VideoCfg` (`core/VideoConfig.kt`).
- Produces (Composable, `internal`):
  - `fun LauncherScreen(cfg: VideoCfg, banDem: Boolean, dangChon: Destination, nowMs: Long, onChon: (Destination) -> Unit)`
  - trong file (private): `Dock(dangChon, onChon)`, `TopBar(nowMs, banDem)`, `HomeScreen(cfg)`, `PlaceholderScreen(d: Destination)`.

Bố cục: `Row{ Dock(rộng ~96dp) ; Column{ TopBar(cao ~56dp) ; vùng nội dung fillMaxSize } }`.
Dock: `Column` 6 ô chia đều (`weight(1f)`), mỗi ô `clickable { onChon(d) }`, ô `dangChon` nền cam mờ + chữ/icon cam.
Vùng nội dung: `when(dangChon){ HOME -> HomeScreen(cfg); else -> PlaceholderScreen(dangChon) }`.
HomeScreen: "SK" cam cỡ lớn, đồng hồ lớn (`dinhDangGio(nowMs, ZoneId.systemDefault())`), một dòng trạng thái "Đang chiếu" chấm xanh.
PlaceholderScreen: `d.nhan` + "Đang phát triển" + một dòng ghi chú ngắn.
Màu lấy từ bảng ở Global Constraints. Dùng icon Material (`Icons.*`) hoặc chữ cái đại diện — người làm tự chọn.

- [ ] **Step 1: Viết `LauncherScreen.kt`** theo Interfaces. Không có test đơn vị cho Compose; đúng/sai kiểm bằng build + DHU ở Task 3. Giữ mọi thành phần trong một cây Compose (không cửa sổ phụ).
- [ ] **Step 2: Build xác nhận biên dịch** — `gradle --no-daemon assembleBench` ĐẠT.
- [ ] **Step 3: Commit** — `git add app/src/main/java/vn/sklight/car/car/LauncherScreen.kt && git commit -m "Tang2: UI launcher Compose (dock trai, thanh tren, Home, gio cho)"`

---

### Task 3: Gắn launcher vào phiên chiếu + chạm thật (`car/CarPresentation.kt`, `car/CarService.kt`)

**Files:**
- Modify: `app/src/main/java/vn/sklight/car/car/CarPresentation.kt`
- Modify: `app/src/main/java/vn/sklight/car/car/CarService.kt`

**Interfaces:**
- Consumes: `LauncherScreen` (Task 2); `TouchAction` (`proto/input.proto`: ACTION_DOWN=0, ACTION_UP=1, ACTION_MOVE=2); `mapTouch` (`car/Touch.kt`).
- `CarPresentation` đổi:
  - Thay state `touch: Offset?` + `TestScreen` bằng: state `dangChon: Destination` (mặc định `HOME`) và `nowMs: Long` (cập nhật mỗi giây bằng `LaunchedEffect`); `setContent { LauncherScreen(cfg, laBanDem(resources.configuration.uiMode), dangChon, nowMs) { dangChon = it } }`.
  - Bỏ `fun setTouch`. Thêm `fun dispatchTouch(x: Float, y: Float, motionAction: Int)`: tạo `MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), motionAction, x, y, 0)`, gọi `window?.decorView?.dispatchTouchEvent(ev)`, `ev.recycle()`. Giữ `downTime` = thời điểm của `ACTION_DOWN` gần nhất để chuỗi DOWN→MOVE→UP cùng cử chỉ.
- `CarService.onTouch` đổi: từ `ev.touchEvent` lấy con trỏ đầu và `action`; bỏ qua ACTION_POINTER_*; quy đổi `mapTouch(...)` sang pixel ảo; đổi `TouchAction`→`MotionEvent.ACTION_DOWN/UP/MOVE`; `main.post { presentation?.dispatchTouch(px, py, motionAction) }` (phải chạy trên luồng chính).

- [ ] **Step 1: Sửa `CarPresentation.kt`** — thêm `dangChon`/`nowMs`, dùng `LauncherScreen`, thêm `dispatchTouch`, bỏ `setTouch` và chấm đỏ. Giữ nguyên vòng đời/dismiss/cancel.
- [ ] **Step 2: Sửa `CarService.onTouch`** — ánh xạ action + `main.post { dispatchTouch(...) }`. Xoá lời gọi `setTouch`.
- [ ] **Step 3: Build** — `gradle --no-daemon assembleBench` và `testReleaseUnitTest`/`testBenchUnitTest` ĐẠT (test cũ không hỏng).
- [ ] **Step 4: Kiểm trên DHU** (quy trình đã biết: forward 5277, bật "Thử bàn (DHU)", mở `desktop-head-unit -a 127.0.0.1:5277`). Xác nhận:
  (a) màn xe hiện launcher: dock trái 6 ô, thanh trên có giờ chạy, Home có "SK" + đồng hồ;
  (b) click ô **Bản đồ** → vùng nội dung đổi sang "Đang phát triển"; click **Trang chủ** → về Home (Review Focus: chạm đổi đúng mục);
  (c) click vào **vùng nội dung** (không phải dock) → không đổi mục (Review Focus: ngoài dock không misfire);
  (d) nếu đổi được cấu hình hình trong DHU sang 1280×720 thì xác nhận layout không vỡ; không đổi được thì ghi "chưa phủ".
- [ ] **Step 5: Commit** — `git add -A && git commit -m "Tang2: gan launcher vao phien chieu, bom cham that vao Compose"`

---

## Ghi chú thực thi

- Lát này **không cần xe thật**; mọi kiểm ở DHU.
- Sau khi xong 3 task và DHU đạt: dùng superpowers:finishing-a-development-branch để quyết hợp nhất (nhánh `sk-carplay`, gốc là nhánh này đã có tầng 1+2-hình).
- Kênh cảm biến ngày/đêm, nội dung thật của 5 đích: các lát sau, ngoài kế hoạch này.
