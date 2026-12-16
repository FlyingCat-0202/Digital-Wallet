package categorizer

import "strings"

const (
	CategoryFood      = "FOOD"
	CategoryHousing   = "HOUSING"
	CategoryUtilities = "UTILITIES"
	CategoryShopping  = "SHOPPING"
	CategorySaving    = "SAVING"
	CategoryTransfer  = "TRANSFER"
	CategoryFee       = "FEE"
)

type rule struct {
	category string
	keywords []string
}

var keywordRules = []rule{
	{
		category: CategoryFood,
		keywords: []string{
			"cafe", "coffee", "ca phe", "com ", "com trua", "com toi", "pho", "bun ",
			"tra sua", "an uong", "food", "grabfood", "shopeefood", "highlands",
			"starbucks", "nha hang", "quan an", "pizza", "burger",
		},
	},
	{
		category: CategoryHousing,
		keywords: []string{
			"tien nha", "tien tro", "dat coc", "thue nha", "chung cu", "housing", "rent",
		},
	},
	{
		category: CategoryUtilities,
		keywords: []string{
			"tien dien", "tien nuoc", "internet", "wifi", "dien thoai", "evn",
			"vnpt", "fpt", "viettel", "bill", "hoa don",
		},
	},
	{
		category: CategoryShopping,
		keywords: []string{
			"shopee", "lazada", "tiki", "mua sam", "shopping", "uniqlo", "zara",
			"sieu thi", "winmart", "bach hoa", "coopmart",
		},
	},
}

// Categorize applies the deterministic SRS FR-TX-02 priority rules.
func Categorize(railType, note string) string {
	rail := strings.ToUpper(strings.TrimSpace(railType))
	if rail == "SAVING_OPEN" || rail == "SAVING_SETTLE" {
		return CategorySaving
	}

	normalized := " " + foldVietnamese(strings.ToLower(strings.TrimSpace(note))) + " "
	for _, r := range keywordRules {
		for _, kw := range r.keywords {
			if strings.Contains(normalized, kw) {
				return r.category
			}
		}
	}

	if rail == "CARD_POS" {
		return CategoryShopping
	}
	return CategoryTransfer
}

func foldVietnamese(s string) string {
	var b strings.Builder
	b.Grow(len(s))
	for _, r := range s {
		switch r {
		case 'à', 'á', 'ạ', 'ả', 'ã', 'â', 'ầ', 'ấ', 'ậ', 'ẩ', 'ẫ', 'ă', 'ằ', 'ắ', 'ặ', 'ẳ', 'ẵ':
			b.WriteByte('a')
		case 'è', 'é', 'ẹ', 'ẻ', 'ẽ', 'ê', 'ề', 'ế', 'ệ', 'ể', 'ễ':
			b.WriteByte('e')
		case 'ì', 'í', 'ị', 'ỉ', 'ĩ':
			b.WriteByte('i')
		case 'ò', 'ó', 'ọ', 'ỏ', 'õ', 'ô', 'ồ', 'ố', 'ộ', 'ổ', 'ỗ', 'ơ', 'ờ', 'ớ', 'ợ', 'ở', 'ỡ':
			b.WriteByte('o')
		case 'ù', 'ú', 'ụ', 'ủ', 'ũ', 'ư', 'ừ', 'ứ', 'ự', 'ử', 'ữ':
			b.WriteByte('u')
		case 'ỳ', 'ý', 'ỵ', 'ỷ', 'ỹ':
			b.WriteByte('y')
		case 'đ':
			b.WriteByte('d')
		default:
			b.WriteRune(r)
		}
	}
	return b.String()
}
