package com.phonestore.dto.imports;

import java.math.BigDecimal;
import java.util.List;

public record PurchaseOrderItemRequest(
        String maSanPham,
        Integer soLuong,
        BigDecimal donGiaNhap,
        List<String> imeis
) {
}
