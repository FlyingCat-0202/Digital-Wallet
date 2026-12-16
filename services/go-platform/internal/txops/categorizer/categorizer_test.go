package categorizer

import "testing"

func TestCategorizeRules(t *testing.T) {
	cases := []struct {
		name     string
		rail     string
		note     string
		expected string
	}{
		{"saving open overrides note", "SAVING_OPEN", "Tiền ăn để dành", CategorySaving},
		{"saving settle", "SAVING_SETTLE", "Tat toan so 6 thang", CategorySaving},
		{"vietnamese coffee", "CARD_POS", "Cà phê Highlands", CategoryFood},
		{"vietnamese rent", "NAPAS_247", "Đặt cọc tiền nhà tháng 12", CategoryHousing},
		{"electricity bill", "INTERNAL", "Thanh toán tiền điện EVN", CategoryUtilities},
		{"shopping keyword", "INTERNAL", "Mua sắm Shopee", CategoryShopping},
		{"pos default shopping", "CARD_POS", "POS MERCHANT #9912", CategoryShopping},
		{"internal default transfer", "INTERNAL", "Chuyển tiền cho Minh", CategoryTransfer},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			got := Categorize(tc.rail, tc.note)
			if got != tc.expected {
				t.Fatalf("Categorize(%q, %q) = %q, want %q", tc.rail, tc.note, got, tc.expected)
			}
		})
	}
}
