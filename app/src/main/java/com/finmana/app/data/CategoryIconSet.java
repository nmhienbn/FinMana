package com.finmana.app.data;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Ordered, searchable Lucide icons available to every category. */
public final class CategoryIconSet {
    public static final class Section {
        private final String vietnameseTitle;
        private final String englishTitle;
        private final List<String> keys;

        private Section(String vietnameseTitle, String englishTitle, List<String> keys) {
            this.vietnameseTitle = vietnameseTitle;
            this.englishTitle = englishTitle;
            this.keys = Collections.unmodifiableList(keys);
        }

        public String vietnameseTitle() { return vietnameseTitle; }
        public String englishTitle() { return englishTitle; }
        public List<String> keys() { return keys; }
    }

    private static final class Entry {
        final String key;
        final String keywords;

        Entry(String key, String keywords) {
            this.key = key;
            this.keywords = keywords;
        }
    }

    private static final List<Section> SECTIONS = buildSections();
    private static final List<String> KEYS;
    private static final Map<String, String> SEARCH_TEXT;

    static {
        List<String> keys = new ArrayList<>();
        Map<String, String> search = new LinkedHashMap<>();
        for (Entry entry : entries()) {
            if (search.put(entry.key, normalize(entry.key + " " + entry.keywords)) != null) {
                throw new IllegalStateException("Duplicate category icon: " + entry.key);
            }
            keys.add(entry.key);
        }
        KEYS = Collections.unmodifiableList(keys);
        SEARCH_TEXT = Collections.unmodifiableMap(search);
    }

    private CategoryIconSet() {}

    public static List<Section> sections() { return SECTIONS; }
    public static List<String> keys() { return KEYS; }
    public static boolean isKnown(String key) { return key != null && SEARCH_TEXT.containsKey(key); }

    public static boolean matches(String key, String query) {
        String searchable = SEARCH_TEXT.get(key);
        if (searchable == null) return false;
        String normalizedQuery = normalize(query);
        return normalizedQuery.isEmpty() || searchable.contains(normalizedQuery);
    }

    private static List<Section> buildSections() {
        List<Section> sections = new ArrayList<>();
        int from = 0;
        List<Entry> all = entries();
        int[] sizes = {18, 12, 22, 14, 12, 7, 14, 14, 10, 17};
        String[][] titles = {
            {"Ăn uống", "Food & drink"},
            {"Di chuyển", "Transport"},
            {"Nhà cửa & hoá đơn", "Home & bills"},
            {"Tài chính", "Finance"},
            {"Mua sắm & làm đẹp", "Shopping & beauty"},
            {"Sức khoẻ & thể thao", "Health & sport"},
            {"Giải trí & học tập", "Entertainment & education"},
            {"Gia đình & bạn bè", "Family & friends"},
            {"Công việc", "Work"},
            {"Khác", "Other"}
        };
        for (int i = 0; i < sizes.length; i++) {
            List<String> keys = new ArrayList<>();
            for (Entry entry : all.subList(from, from + sizes[i])) keys.add(entry.key);
            sections.add(new Section(titles[i][0], titles[i][1], keys));
            from += sizes[i];
        }
        return Collections.unmodifiableList(sections);
    }

    private static Entry icon(String key, String keywords) { return new Entry(key, keywords); }

    private static List<Entry> entries() {
        return Arrays.asList(
            icon("utensils", "an uong ăn uống com cơm food meal dining"),
            icon("utensils-crossed", "an uong ăn uống dao dia dao dĩa restaurant dining cutlery"),
            icon("soup", "pho phở bun bún lau lẩu soup broth noodle"),
            icon("pizza", "pizza do an nhanh đồ ăn nhanh fast food italian"),
            icon("sandwich", "banh mi bánh mì sandwich bread lunch"),
            icon("coffee", "ca phe cà phê cafe coffee drink beverage"),
            icon("cup-soda", "nuoc ngot nước ngọt tra sua trà sữa soda soft drink milk tea"),
            icon("beer", "bia beer alcohol drink pub"),
            icon("wine", "ruou vang rượu vang ruou rượu wine alcohol drink"),
            icon("cake-slice", "banh ngot bánh ngọt banh sinh nhat bánh sinh nhật cake dessert"),
            icon("ice-cream-cone", "kem ice cream dessert sweet"),
            icon("cookie", "an vat ăn vặt banh quy bánh quy cookie snack biscuit"),
            icon("apple", "tao táo trai cay trái cây hoa qua hoá quả apple fruit healthy"),
            icon("salad", "salad rau cu rau củ healthy vegetables vegan"),
            icon("croissant", "banh croissant bánh sừng bo bỏ pastry breakfast bread"),
            icon("egg-fried", "trung trứng trung chien trứng chiên egg breakfast fried"),
            icon("popcorn", "bong ngo bỏng ngô popcorn snack cinema movie"),
            icon("candy", "keo kẹo candy sweet sugar"),

            icon("car", "xe hoi xe hơi o to ô tô car automobile drive"),
            icon("car-taxi-front", "taxi xe taxi cab car ride"),
            icon("bus", "xe buyt xe buýt bus public transport coach"),
            icon("train-front", "tau hoa tàu hỏa tau lua tàu lửa train railway metro"),
            icon("bike", "xe dap xe đạp bike bicycle cycling"),
            icon("motorbike", "xe may xe máy mo to mô tô grab motorbike motorcycle scooter"),
            icon("fuel", "xang xe xăng xe xang dau xăng dầu fuel petrol gas station"),
            icon("parking-meter", "do xe đỗ xe gui xe gửi xe bai do bãi đỗ parking meter"),
            icon("plane", "may bay máy bay du lich du lịch flight plane airport travel"),
            icon("ship", "tau thuyen tàu thuyền ship boat ferry cruise"),
            icon("map-pin", "dia diem địa điểm vi tri vị trí ban do bản đồ map pin location"),
            icon("navigation", "dinh vi định vị chi duong chỉ đường navigation direction compass"),

            icon("house", "nha nhà nha o nhà ở phong tro phòng trọ house housing family"),
            icon("home", "nha nhà to am tổ ấm home residence household"),
            icon("building", "toa nha tòa nhà chung cu chung cư building apartment office"),
            icon("building-2", "toa nha tòa nhà van phong văn phòng building company office"),
            icon("bed", "giuong giường phong ngu phòng ngủ bed bedroom sleep hotel"),
            icon("sofa", "ghe sofa ghế salon phong khach phòng khách sofa couch furniture"),
            icon("lamp", "den ban đèn bàn den đèn lamp light furniture"),
            icon("lightbulb", "den đèn sang sáng y tuong ý tưởng lightbulb electricity idea"),
            icon("zap", "dien điện tien dien tiền điện electricity power energy zap"),
            icon("droplet", "nuoc nước tien nuoc tiền nước giot nuoc giọt nước water droplet utility"),
            icon("flame", "gas lua lửa gas bep bếp flame fire heating"),
            icon("wifi", "internet mang mạng wifi wireless connection broadband"),
            icon("phone", "dien thoai điện thoại cuoc goi cuộc gọi phone telephone call landline"),
            icon("smartphone", "dien thoai điện thoại di dong di động smartphone mobile phone"),
            icon("tv", "ti vi tivi truyen hinh truyền hình tv television entertainment"),
            icon("plug", "o cam ổ cắm phich cam phích cắm dien điện plug electric outlet"),
            icon("wrench", "sua chua sửa chữa co le cờ lê wrench repair tool maintenance"),
            icon("hammer", "bua búa sua chua sửa chữa hammer repair construction tool"),
            icon("key-round", "chia khoa chìa khóa nha nhà key access security rent"),
            icon("receipt", "hoa don hóa đơn bien lai biên lai receipt bill payment"),
            icon("receipt-text", "hoa don hóa đơn chung tu chứng từ receipt invoice bill document"),
            icon("file-text", "tai lieu tài liệu giay to giấy tờ file document text bill"),

            icon("credit-card", "the tín dụng the tin dung thẻ tín dụng tra no trả nợ credit card payment debt"),
            icon("wallet", "vi ví tien tiền wallet money cash payment"),
            icon("banknote", "tien mat tiền mặt tien tiền banknote cash money bill"),
            icon("coins", "tien tiền dong xu đồng xu thu nhap thu nhập coins money income"),
            icon("piggy-bank", "tiet kiem tiết kiệm heo dat heo đất piggy bank savings deposit"),
            icon("landmark", "ngan hang ngân hàng bank landmark institution finance"),
            icon("hand-coins", "cho vay đi vay đi vay muon mượn no nợ hand coins loan lend borrow"),
            icon("handshake", "chi ho chi hộ thu ho thu hộ hop tac hợp tác handshake agreement deal"),
            icon("trending-up", "dau tu đầu tư tang tăng chung khoan chứng khoán trending up growth profit"),
            icon("trending-down", "giam giảm lo lỗ suy giam suy giảm trending down loss decline"),
            icon("chart-line", "bieu do biểu đồ bao cao báo cáo chart line analytics statistics"),
            icon("percent", "phan tram phần trăm lai suat lãi suất giam gia giảm giá percent discount interest"),
            icon("badge-dollar-sign", "tien thuong tiền thưởng doanh thu dollar money price badge salary"),
            icon("gem", "da quy đá quý trang suc trang sức gem diamond jewelry luxury"),

            icon("shopping-cart", "mua ho mua hộ gio hang giỏ hàng shopping cart supermarket buy"),
            icon("shopping-basket", "gio mua sam giỏ mua sắm cho chợ shopping basket market groceries"),
            icon("shopping-bag", "mua sam mua sắm tui mua hang túi mua hàng shopping bag shop"),
            icon("store", "cua hang cửa hàng ban hang bán hàng store shop retail business"),
            icon("shirt", "quan ao quần áo ao áo thoi trang thờ trang shirt clothes fashion"),
            icon("footprints", "giay dep giày dép giay sneaker giày footprints shoes walking"),
            icon("glasses", "kinh mat kính mắt kinh ram kính râm glasses eyewear sunglasses"),
            icon("watch", "dong ho đồng hồ deo tay đeo tay watch time accessory"),
            icon("scissors", "cat toc cắt tóc keo kéo lam dep làm đẹp scissors haircut salon"),
            icon("sparkles", "lam dep làm đẹp my pham mỹ phẩm ai sparkle beauty cosmetics ai"),
            icon("spray-can", "nuoc hoa nước hoa xit xịt my pham mỹ phẩm spray perfume cosmetics"),
            icon("bath", "tam tắm phong tam phòng tắm ve sinh vệ sinh bath bathroom hygiene"),

            icon("heart-pulse", "suc khoe sức khỏe benh bệnh kham khám heart pulse health medical"),
            icon("pill", "thuoc thuốc vien thuoc viên thuốc y te y tế pill medicine pharmacy"),
            icon("stethoscope", "bac si bác sĩ kham benh khám bệnh stethoscope doctor medical clinic"),
            icon("hospital", "benh vien bệnh viện cap cuu cấp cứu hospital clinic emergency"),
            icon("syringe", "tiem chich tiêm chích vaccine tiêm vaccination syringe injection needle"),
            icon("activity", "van dong vận động tap luyen tập luyện yoga activity fitness exercise"),
            icon("dumbbell", "the thao thể thao gym cau long cầu lông dumbbell fitness workout sport"),

            icon("gamepad-2", "giai tri giải trí tro choi trò chơi game gaming controller play"),
            icon("film", "phim xem phim điện ảnh dien anh film movie cinema"),
            icon("clapperboard", "phim điện ảnh dien anh quay phim clapperboard film cinema video"),
            icon("music", "am nhac âm nhạc bai hat bài hát music song concert"),
            icon("headphones", "tai nghe nghe nhac nghe nhạc headphones audio music podcast"),
            icon("ticket", "ve vé xem phim concert hòa nhạc hoa nhac ticket event cinema"),
            icon("camera", "chup anh chụp ảnh may anh máy ảnh camera photography photo"),
            icon("palette", "nghe thuat nghệ thuật ve vẽ mau sắc màu sắc palette art paint design"),
            icon("book-open", "sach sách doc đọc hoc tập học tập book open reading study"),
            icon("book", "sach sách giao trinh giáo trình book reading library study"),
            icon("graduation-cap", "hoc tap học tập hoc phi học phí tot nghiep tốt nghiệp graduation education degree"),
            icon("school", "truong hoc trường học giao duc giáo dục school education class"),
            icon("pencil", "viet viết but chì bút chì hoc tập học tập pencil write edit stationery"),
            icon("backpack", "ba lo balo cap sach cặp sách backpack school bag student"),

            icon("users", "ban be bạn bè gia dinh gia đình nhom nhóm users people friends family"),
            icon("user", "ca nhan cá nhân nguoi người ban be bạn bè user person profile"),
            icon("baby", "con cai con cái tre em trẻ em em be em bé baby child infant"),
            icon("dog", "thu cung thú cưng cho cún chó dog pet puppy animal"),
            icon("cat", "thu cung thú cưng meo mèo cat pet kitten animal"),
            icon("paw-print", "thu cung thú cưng cho meo chó mèo paw print pet animal veterinary"),
            icon("gift", "qua tang quà tặng qua quà gift present surprise birthday"),
            icon("party-popper", "thuong thưởng tiec tiệc chuc mung chúc mừng party popper celebration reward"),
            icon("cake", "sinh nhat sinh nhật banh kem bánh kem cake birthday celebration"),
            icon("heart", "tinh yeu tình yêu yeu thuong yêu thương heart love favourite"),
            icon("flower", "hoa hoa tang hoa tặng hoa flower bouquet gift garden"),
            icon("tree-pine", "cay xanh cây xanh thien nhien thiên nhiên tree pine nature forest"),
            icon("sun", "mat troi mặt trời nang nắng du lich du lịch sun summer weather"),
            icon("umbrella", "o du ô dù mua mưa bao hiem bảo hiểm umbrella rain protection"),

            icon("briefcase", "cong viec công việc luong lương briefcase work business salary job"),
            icon("laptop", "may tinh máy tính laptop lam viec làm việc work computer freelance"),
            icon("monitor", "man hinh màn hình may tinh máy tính monitor screen computer work"),
            icon("printer", "may in máy in in an in ấn printer printing office document"),
            icon("package", "hang hoa hàng hóa don hang đơn hàng khac chi khác chi package box parcel"),
            icon("truck", "xe tai xe tải van chuyen vận chuyển giao hang giao hàng truck delivery logistics"),
            icon("mail", "thu thư buu dien bưu điện mail email letter post"),
            icon("send", "gui gửi chuyen khoan chuyển khoản send transfer message paper plane"),
            icon("globe", "toan cau toàn cầu internet quoc te quốc tế globe world international web"),
            icon("cloud", "dam may đám mây luu tru lưu trữ cloud storage online backup"),

            icon("shield", "bao ve bảo vệ an toan an toàn shield security protection insurance"),
            icon("shield-check", "bao hiem bảo hiểm an toan an toàn shield check verified insurance security"),
            icon("heart-handshake", "tu thien từ thiện giup do giúp đỡ heart handshake charity support care"),
            icon("church", "nha tho nhà thờ ton giao tôn giáo church religion worship charity"),
            icon("hand-heart", "quyen gop quyên góp tu thien từ thiện hand heart donate charity care"),
            icon("tag", "khac khác chua phan loai chưa phân loại tag label category"),
            icon("circle-help", "tro giup trợ giúp thac mac thắc mắc circle help question support"),
            icon("ellipsis", "khac khác them thêm ellipsis more options miscellaneous"),
            icon("circle-dot", "diem điểm chon chọn circle dot select status"),
            icon("star", "yeu thich yêu thích noi bat nổi bật star favourite rating"),
            icon("bookmark", "danh dau đánh dấu luu lưu bookmark save favourite"),
            icon("calendar", "lich lịch ngay thang ngày tháng calendar date schedule event"),
            icon("alarm-clock", "bao thuc báo thức nhac nho nhắc nhở alarm clock reminder time"),
            icon("clock", "thoi gian thờ gian gio giờ clock time schedule"),
            icon("repeat", "lap lai lặp lại dinh ky định kỳ repeat recurring subscription"),
            icon("refresh-cw", "lam moi làm mới dong bo đồng bộ refresh reload sync update"),
            icon("arrow-left-right", "chuyen doi chuyển đổi trao doi trao đổi arrow left right transfer swap")
        );
    }

    private static String normalize(String value) {
        if (value == null) return "";
        String withoutAccents = Normalizer.normalize(value, Normalizer.Form.NFD)
            .replaceAll("\\p{M}+", "")
            .replace('đ', 'd').replace('Đ', 'D');
        return withoutAccents.toLowerCase(Locale.ROOT)
            .replaceAll("[^a-z0-9]+", " ")
            .trim();
    }
}
