package com.phonestore.dto.imports;

import java.math.BigDecimal;
import java.util.List;

public record PurchaseOrderRequest(
        String maPhieuNhap,
        String maNhaCungCap,
        String maNhanVien,
        String ghiChu,
        BigDecimal daThanhToan,
        List<PurchaseOrderItemRequest> items
) {
}
