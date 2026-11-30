# FinMana

Ứng dụng Android ghi thu chi **tự động từ thông báo biến động số dư** của ngân hàng, nhắc bạn ghi lý do từng khoản, chia bill với bạn bè và đồng bộ hai chiều với Google Sheets.

> 🇬🇧 English: FinMana turns Vietnamese bank balance notifications into a personal ledger — quick-note popups, split transactions, shared bills and debts, budgets, and two-way Google Sheets sync. The app is available in Vietnamese and English.

<p align="center">
  <img src="docs/screenshots/dashboard.png" width="200" alt="Tổng quan">
  <img src="docs/screenshots/transactions.png" width="200" alt="Giao dịch">
  <img src="docs/screenshots/share-bill.png" width="200" alt="Chia bill">
  <img src="docs/screenshots/debts-receivable.png" width="200" alt="Công nợ">
</p>
<p align="center">
  <img src="docs/screenshots/dashboard-debts.png" width="200" alt="Top danh mục và công nợ">
  <img src="docs/screenshots/budget.png" width="200" alt="Ngân sách">
  <img src="docs/screenshots/debts-payable.png" width="200" alt="Tôi nợ người khác">
  <img src="docs/screenshots/dashboard-en-dark.png" width="200" alt="English, dark mode">
</p>

<sub>Ảnh chụp từ bản <code>demo</code> với dữ liệu và tên người hoàn toàn giả lập.</sub>

## Tính năng

**Ghi nhận tự động**
- Đọc thông báo ngân hàng/ví qua `NotificationListenerService` (MB Bank, BIDV, …), nhận dạng số tiền, chiều tiền, người nhận/gửi bằng parser cục bộ; pattern đã học và AI (OpenAI-compatible) là phương án dự phòng.
- **Pop-up ghi chú nhanh** ngay khi có giao dịch: trả lời trực tiếp trên thông báo, chọn nhanh danh mục, hoặc mở màn ghi chú. Nhắc hằng ngày lúc 20:00 nếu còn giao dịch chưa ghi chú.
- Tự đánh dấu **chuyển khoản nội bộ** giữa các tài khoản của bạn (không tính thu/chi).

**Chia tiền & công nợ**
- **Tách khoản**: một lần chuyển khoản → nhiều phần với danh mục/ghi chú riêng (ví dụ nhờ bạn mua hộ nhiều món rồi trả một lần).
- **Chia bill**: nhập tên từng người (gợi ý từ lịch sử), chọn *Chia đều* hoặc *Tuỳ chỉnh*, có thể *không tính tôi*. Chi tiêu cá nhân chỉ tính phần của bạn.
- **Công nợ hai chiều**: *Người khác nợ tôi* và *Tôi nợ người khác* (họ trả hộ hoặc vay tiền), xem theo từng người, trả một phần, gửi lời nhắc qua share sheet.
- **Tự nhận ra tiền trả nợ**: khi tiền vào/ra khớp tên người đang nợ, pop-up gợi ý ghép vào khoản nợ (phân bổ khoản cũ trước, một lần trả có thể chia cho nhiều bill). Không bao giờ tự ghép khi bạn chưa xác nhận.

**Theo dõi**
- Tổng quan theo ngày/tuần/tháng/quý/năm, so sánh kỳ trước, top danh mục, biểu đồ thu/chi.
- Ngân sách theo danh mục với cảnh báo khi sắp vượt.
- Tìm kiếm, lọc *Chưa phân loại / Chưa ghi chú / Cần kiểm tra*, thùng rác 30 ngày.

**Giao diện & dữ liệu**
- Material 3, sáng/tối/theo hệ thống, 4 bảng màu; tiếng Việt và tiếng Anh (chọn trong *Cài đặt → Giao diện* hoặc theo ngôn ngữ app của Android 13+).
- **Google Sheets hai chiều**: mỗi năm một spreadsheet, mỗi tháng một bảng (Google Sheets Table) có kiểu cột, định dạng tiền và ngày; sửa trên Sheet sẽ được kéo về app.

## Bản demo (dữ liệu giả)

Build type `demo` cài song song với bản thật (`com.finmana.app.demo`), dùng database riêng và tự nạp ~60 giao dịch giả để thử app hoặc chụp màn hình — không đọc thông báo, không đồng bộ Google.

```powershell
.\gradlew.bat assembleDemo
```

```powershell
adb install -r app\build\outputs\apk\demo\app-demo.apk
```

## Chạy project

Yêu cầu:

- JDK 17
- Android SDK Platform 35 và Build Tools
- Thiết bị/emulator Android 8.0 trở lên, có Google Play Services

Mở project bằng Android Studio, hoặc chạy:

```powershell
.\gradlew.bat assembleDebug
```

## Kết nối điện thoại qua ADB

1. Mở **Cài đặt → Giới thiệu điện thoại**, nhấn **Số bản dựng / Build number** 7 lần để bật chế độ nhà phát triển.
2. Mở **Tùy chọn nhà phát triển / Developer options**, bật **USB debugging / Gỡ lỗi USB**.
3. Kết nối điện thoại với máy tính bằng cáp USB hỗ trợ truyền dữ liệu, chọn chế độ USB **Truyền tệp / File Transfer**.
4. Chấp nhận hộp thoại **Allow USB debugging** trên điện thoại.
5. Kiểm tra kết nối:

```powershell
adb devices
```

Kết quả đúng:

```
List of devices attached
ABC123456    device
```

Nếu hiện `unauthorized`, mở khóa điện thoại và chấp nhận quyền USB debugging.

Cài APK lên điện thoại:

```powershell
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

Một số hãng yêu cầu thêm:

- **Xiaomi**: bật USB debugging (Security settings) và Install via USB.
- **Samsung**: cài Samsung USB Driver nếu máy tính không nhận.
- **Oppo/Vivo/Realme**: bật thêm USB installation trong Developer options.

## Cấu hình Google

### 1. Tạo project và bật API

1. Tạo project trong [Google Cloud Console](https://console.cloud.google.com/).
2. Mở **APIs & Services → Library**, tìm và bật lần lượt:
   - **Google Drive API**
   - **Google Sheets API**

> **Lưu ý**: Cloud Storage API không phải Google Drive API. Cloud Storage dùng cho bucket của Google Cloud, còn FinMana cần Google Drive của người dùng.

> Google Drive API và Google Sheets API **không mất tiền** cho ứng dụng cá nhân hoặc lượng người dùng nhỏ. Google áp dụng giới hạn số request theo phút; nếu vượt quota, request bị từ chối với lỗi 429, Google không tự động tính phí. Chi phí có thể phát sinh từ API AI, backend riêng, hoặc phí tài khoản Google Play Developer khi phát hành app.

### 2. Cấu hình OAuth consent screen (Google Auth Platform)

Google đã đổi OAuth consent screen thành khu vực **Google Auth Platform**.

1. Mở [Google Auth Platform](https://console.cloud.google.com/auth/), chọn đúng project, nhấn **Get started** nếu lần đầu.
2. **Branding**: điền App name (`FinMana`), User support email, Developer contact information. App logo và App domain có thể bỏ qua khi thử nghiệm. Nhấn **Save**.
3. **Audience**:
   - Chọn **External** nếu dùng tài khoản Gmail cá nhân.
   - Giữ Publishing status: **Testing**.
   - Trong **Test users**, nhấn **Add users** và thêm địa chỉ Gmail sẽ đăng nhập trên điện thoại. Khi app ở chế độ Testing, chỉ tài khoản trong danh sách Test users mới đăng nhập được.
4. **Data Access → Add or remove scopes**:
   - Tìm Google Drive API, chọn: `https://www.googleapis.com/auth/drive.file`
   - Tìm Google Sheets API, chọn: `https://www.googleapis.com/auth/spreadsheets`
   - Nếu không tìm thấy scope, nhập URI đầy đủ vào ô **Manually add scopes**.
   - Nhấn **Update**, sau đó **Save**.

Ý nghĩa quyền:

| Scope | Ý nghĩa |
|---|---|
| `drive.file` | App chỉ quản lý file Drive do app tạo hoặc người dùng chia sẻ cho app |
| `spreadsheets` | Đọc và chỉnh sửa Google Sheets |

> Không chọn scope `https://www.googleapis.com/auth/drive` — scope này cho quyền truy cập toàn bộ Drive và khó được Google phê duyệt hơn.

### 3. Tạo OAuth Client ID

1. Mở **Clients → Create client**.
2. Chọn loại **Android**.
3. Điền package: `com.finmana.app` (bản demo dùng `com.finmana.app.demo`, không cần đăng nhập Google).
4. Lấy SHA-1 debug key:

```powershell
.\gradlew.bat signingReport
```

5. Điền SHA-1 được hiển thị trong mục **Variant: debug**.

> Với app chỉ dùng cá nhân hoặc test, chưa cần gửi Google xét duyệt. Tài khoản phải nằm trong Test users và có thể gặp cảnh báo app chưa được xác minh.

## Cấu hình AI

Trong tab **Cài đặt**, nhập URL đầy đủ của endpoint chat completions và API key, sau đó nhấn **Lấy model** để tự động tải danh sách model có sẵn. Ví dụ URL:

```text
https://api.example.com/v1/chat/completions
```

API key hiện được lưu cục bộ bằng SharedPreferences. Với bản production, nên đưa lời gọi AI qua backend riêng hoặc mã hóa secret bằng Android Keystore; không nên phát hành APK chứa key dùng chung.

## Cấu trúc Google Sheet

Khi đồng bộ lần đầu, FinMana tìm hoặc tạo trong Google Drive:

```
FinMana/                        ← thư mục
  FinMana 2026                  ← spreadsheet cho năm 2026
    01 … 12                     ← mỗi tháng một sheet, dữ liệu là một Table
    Tách khoản                  ← các phần của giao dịch đã tách / chia bill
    Danh mục                    ← danh mục thu/chi
  FinMana 2027                  ← tự tạo khi có giao dịch năm mới
```

**Bảng hằng tháng (A:R)**

| Cột | Ý nghĩa |
|---|---|
| Thời gian | `dd/MM/yyyy HH:mm:ss` |
| Loại | `INCOME` / `EXPENSE` (dropdown) |
| Số tiền | Tiền VND |
| Danh mục, Ghi chú | Danh mục tham chiếu sheet `Danh mục` |
| Nguồn, Parser, Package, Thông báo gốc | Nguồn gốc giao dịch |
| Mã ĐB | Mã đồng bộ; để trống khi nhập tay → app tự gán và ghi ngược lên Sheet |
| Ứng hộ, Nguồn nợ, Hoàn cho mã ĐB | Phần trả hộ người khác, người nợ, khoản nợ được trả |
| Chuyển nội bộ, Từ tài khoản, Đến tài khoản | Chuyển tiền giữa tài khoản của bạn |
| Phân loại nghiệp vụ | Thu/chi thông thường, Ứng hộ / chia bill, Tiền hoàn ứng, … |
| Loại công nợ | Trống, `PAYABLE_PAID_FOR_ME` (người khác trả hộ tôi) hoặc `PAYABLE_LOAN` (tôi vay) |

**Bảng Tách khoản (A:L)**: thời gian, loại, số tiền, danh mục, ghi chú, mã giao dịch gốc, mã phần, thứ tự, ứng hộ, nguồn nợ, hoàn cho mã ĐB, loại công nợ.

Cột mới luôn được thêm vào **cuối** bảng; bảng cũ được tự mở rộng, cột và dữ liệu hiện có giữ nguyên. Hàng/cột người dùng tự thêm bên ngoài bảng không bị xoá.

## Luồng đồng bộ

1. Đảm bảo spreadsheet, các sheet và Table tồn tại (chuẩn hoá cột, định dạng).
2. Kéo dữ liệu từ các bảng tháng, Tách khoản và Danh mục.
3. Gán Mã ĐB cho dòng nhập tay và ghi ngược lên Sheet.
4. Gộp vào app: khớp theo Mã ĐB, nếu không có thì theo số tiền, loại và thời gian gần nhất trong cùng ngày (giờ Việt Nam); chỉ tính "cập nhật" khi có trường thật sự thay đổi.
5. Đẩy giao dịch và các phần chưa đồng bộ lên Sheet.

Giao dịch trong thùng rác không được đẩy lên Sheet.

## Lưu ý

- Khi mở app, FinMana kiểm tra quyền đọc thông báo và nhắc nếu chưa cấp.
- Người dùng phải bật quyền đọc thông báo trong Android Settings.
- Một số app ngân hàng ẩn nội dung notification hoặc không phát notification đầy đủ; FinMana không thể đọc phần bị app nguồn che.
- Google sync 2 chiều. Nhấn "Đồng bộ ngay" để đẩy giao dịch mới lên Sheet và kéo giao dịch từ Sheet xuống app.
- Giao dịch nhập tay trên Sheet (để trống Mã ĐB) sẽ được app tự gán ID deterministic và cập nhật lại cột Mã ĐB trên Sheet.
- Giao dịch đã xóa được giữ trong thùng rác 30 ngày trước khi tự xóa vĩnh viễn.
- App loại trừ có thể thêm/bớt trong tab Cài đặt để bỏ qua notification không phải ngân hàng/ví.
- Cần rà soát chính sách Google Play về quyền truy cập notification trước khi phát hành.
