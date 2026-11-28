package com.phonestore.dao;

import com.phonestore.dto.imports.PurchaseOrderItemRequest;
import com.phonestore.dto.imports.PurchaseOrderRequest;
import com.phonestore.dto.imports.PurchaseOrderValidationException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;

@Repository
public class PurchaseOrderDAO {

    private final JdbcTemplate jdbcTemplate;

    public PurchaseOrderDAO(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<Map<String, Object>> layDanhSachNhaCungCap() {
        return jdbcTemplate.query(
                """
                SELECT ma_nha_cung_cap, ten_nha_cung_cap, so_dien_thoai,
                       email, dia_chi, ma_so_thue, COALESCE(cong_no, 0) AS cong_no,
                       trang_thai
                FROM nha_cung_cap
                WHERE trang_thai = 'Dang_hop_tac'
                ORDER BY ten_nha_cung_cap
                """,
                (rs, rowNum) -> {
                    Map<String, Object> supplier = new LinkedHashMap<>();
                    supplier.put("maNhaCungCap", rs.getString("ma_nha_cung_cap"));
                    supplier.put("tenNhaCungCap", rs.getString("ten_nha_cung_cap"));
                    supplier.put("soDienThoai", rs.getString("so_dien_thoai"));
                    supplier.put("email", rs.getString("email"));
                    supplier.put("diaChi", rs.getString("dia_chi"));
                    supplier.put("maSoThue", rs.getString("ma_so_thue"));
                    supplier.put("congNo", rs.getBigDecimal("cong_no"));
                    supplier.put("trangThai", rs.getString("trang_thai"));
                    return supplier;
                }
        );
    }

    public List<Map<String, Object>> layDanhSachPhieuNhap() {
        return jdbcTemplate.query(
                """
                SELECT ma_phieu_nhap, ma_nha_cung_cap, ma_nhan_vien, ngay_nhap,
                       tong_tien, da_thanh_toan,
                       tong_tien - da_thanh_toan AS cong_no_con_lai,
                       trang_thai, ghi_chu
                FROM phieu_nhap
                ORDER BY ngay_nhap DESC, ma_phieu_nhap DESC
                """,
                (rs, rowNum) -> mapPhieuNhap(rs)
        );
    }

    public Map<String, Object> layChiTietPhieuNhap(String maPhieuNhap) {
        List<Map<String, Object>> orders = jdbcTemplate.query(
                """
                SELECT ma_phieu_nhap, ma_nha_cung_cap, ma_nhan_vien, ngay_nhap,
                       tong_tien, da_thanh_toan,
                       tong_tien - da_thanh_toan AS cong_no_con_lai,
                       trang_thai, ghi_chu
                FROM phieu_nhap
                WHERE ma_phieu_nhap = ?
                """,
                (rs, rowNum) -> mapPhieuNhap(rs),
                maPhieuNhap
        );
        if (orders.isEmpty()) {
            throw new NoSuchElementException("Không tìm thấy phiếu nhập.");
        }

        Map<String, Object> order = orders.get(0);
        String supplierId = (String) order.get("maNhaCungCap");
        List<Map<String, Object>> suppliers = jdbcTemplate.query(
                """
                SELECT ma_nha_cung_cap, ten_nha_cung_cap, so_dien_thoai,
                       email, dia_chi, ma_so_thue, COALESCE(cong_no, 0) AS cong_no,
                       trang_thai
                FROM nha_cung_cap
                WHERE ma_nha_cung_cap = ?
                """,
                (rs, rowNum) -> {
                    Map<String, Object> supplier = new LinkedHashMap<>();
                    supplier.put("maNhaCungCap", rs.getString("ma_nha_cung_cap"));
                    supplier.put("tenNhaCungCap", rs.getString("ten_nha_cung_cap"));
                    supplier.put("soDienThoai", rs.getString("so_dien_thoai"));
                    supplier.put("email", rs.getString("email"));
                    supplier.put("diaChi", rs.getString("dia_chi"));
                    supplier.put("maSoThue", rs.getString("ma_so_thue"));
                    supplier.put("congNo", rs.getBigDecimal("cong_no"));
                    supplier.put("trangThai", rs.getString("trang_thai"));
                    return supplier;
                },
                supplierId
        );

        List<Map<String, Object>> items = jdbcTemplate.query(
                """
                SELECT ct.ma_san_pham, sp.ten_san_pham, ct.so_luong,
                       ct.don_gia_nhap, ct.so_luong * ct.don_gia_nhap AS thanh_tien
                FROM chi_tiet_phieu_nhap ct
                JOIN san_pham sp ON sp.ma_san_pham = ct.ma_san_pham
                WHERE ct.ma_phieu_nhap = ?
                ORDER BY ct.ma_chi_tiet_nhap
                """,
                (rs, rowNum) -> {
                    String productId = rs.getString("ma_san_pham");
                    Map<String, Object> detail = new LinkedHashMap<>();
                    detail.put("maSanPham", productId);
                    detail.put("soLuong", rs.getInt("so_luong"));
                    detail.put("donGiaNhap", rs.getBigDecimal("don_gia_nhap"));
                    detail.put("thanhTien", rs.getBigDecimal("thanh_tien"));

                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("detail", detail);
                    item.put("tenSanPham", rs.getString("ten_san_pham"));
                    item.put("imeis", jdbcTemplate.query(
                            """
                            SELECT ma_imei
                            FROM imei_san_pham
                            WHERE ma_phieu_nhap = ? AND ma_san_pham = ?
                            ORDER BY ma_imei
                            """,
                            (imeiRs, imeiRowNum) -> imeiRs.getString("ma_imei"),
                            maPhieuNhap,
                            productId
                    ));
                    return item;
                },
                maPhieuNhap
        );

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("purchaseOrder", order);
        response.put("supplier", suppliers.isEmpty() ? null : suppliers.get(0));
        response.put("items", items);
        return response;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> taoPhieuNhap(PurchaseOrderRequest request) {
        BigDecimal tongTien = validateAndCalculateTotal(request);
        BigDecimal daThanhToan = request.daThanhToan() == null
                ? BigDecimal.ZERO
                : request.daThanhToan();
        BigDecimal congNo = tongTien.subtract(daThanhToan);

        requireReference(
                "SELECT COUNT(*) FROM nha_cung_cap WHERE ma_nha_cung_cap = ? AND trang_thai = 'Dang_hop_tac'",
                request.maNhaCungCap(),
                "Nhà cung cấp không tồn tại hoặc đã ngừng hợp tác."
        );
        requireReference(
                "SELECT COUNT(*) FROM nhan_vien WHERE ma_nhan_vien = ?",
                request.maNhanVien(),
                "Nhân viên lập phiếu không tồn tại."
        );

        Set<String> allImeis = new HashSet<>();
        for (PurchaseOrderItemRequest item : request.items()) {
            requireReference(
                    "SELECT COUNT(*) FROM san_pham WHERE ma_san_pham = ?",
                    item.maSanPham(),
                    "Sản phẩm không tồn tại: " + item.maSanPham()
            );
            for (String imei : item.imeis()) {
                String normalizedImei = imei.trim();
                if (!allImeis.add(normalizedImei)) {
                    throw new PurchaseOrderValidationException("Mã IMEI bị lặp trong phiếu nhập: " + normalizedImei);
                }
                Integer exists = jdbcTemplate.queryForObject(
                        "SELECT COUNT(*) FROM imei_san_pham WHERE ma_imei = ?",
                        Integer.class,
                        normalizedImei
                );
                if (exists != null && exists > 0) {
                    throw new PurchaseOrderValidationException("Mã IMEI đã tồn tại trong kho: " + normalizedImei);
                }
            }
        }

        boolean generatedDebt = isGeneratedColumn("phieu_nhap", "cong_no_con_lai");
        boolean generatedLineTotal = isGeneratedColumn("chi_tiet_phieu_nhap", "thanh_tien");
        if (generatedDebt) {
            jdbcTemplate.update(
                    """
                    INSERT INTO phieu_nhap
                        (ma_phieu_nhap, ma_nha_cung_cap, ma_nhan_vien, tong_tien,
                         da_thanh_toan, trang_thai, ghi_chu)
                    VALUES (?, ?, ?, ?, ?, 'Hoan_thanh', ?)
                    """,
                    request.maPhieuNhap().trim(),
                    request.maNhaCungCap().trim(),
                    request.maNhanVien().trim(),
                    tongTien,
                    daThanhToan,
                    request.ghiChu()
            );
        } else {
            jdbcTemplate.update(
                    """
                    INSERT INTO phieu_nhap
                        (ma_phieu_nhap, ma_nha_cung_cap, ma_nhan_vien, tong_tien,
                         da_thanh_toan, cong_no_con_lai, trang_thai, ghi_chu)
                    VALUES (?, ?, ?, ?, ?, ?, 'Hoan_thanh', ?)
                    """,
                    request.maPhieuNhap().trim(),
                    request.maNhaCungCap().trim(),
                    request.maNhanVien().trim(),
                    tongTien,
                    daThanhToan,
                    congNo,
                    request.ghiChu()
            );
        }

        for (PurchaseOrderItemRequest item : request.items()) {
            BigDecimal thanhTien = item.donGiaNhap().multiply(BigDecimal.valueOf(item.soLuong()));
            if (generatedLineTotal) {
                jdbcTemplate.update(
                        """
                        INSERT INTO chi_tiet_phieu_nhap
                            (ma_phieu_nhap, ma_san_pham, so_luong, don_gia_nhap)
                        VALUES (?, ?, ?, ?)
                        """,
                        request.maPhieuNhap().trim(),
                        item.maSanPham().trim(),
                        item.soLuong(),
                        item.donGiaNhap()
                );
            } else {
                jdbcTemplate.update(
                        """
                        INSERT INTO chi_tiet_phieu_nhap
                            (ma_phieu_nhap, ma_san_pham, so_luong, don_gia_nhap, thanh_tien)
                        VALUES (?, ?, ?, ?, ?)
                        """,
                        request.maPhieuNhap().trim(),
                        item.maSanPham().trim(),
                        item.soLuong(),
                        item.donGiaNhap(),
                        thanhTien
                );
            }

            List<Object[]> imeiRows = new ArrayList<>();
            for (String imei : item.imeis()) {
                imeiRows.add(new Object[]{
                        imei.trim(),
                        item.maSanPham().trim(),
                        request.maPhieuNhap().trim()
                });
            }
            jdbcTemplate.batchUpdate(
                    """
                    INSERT INTO imei_san_pham
                        (ma_imei, ma_san_pham, ma_phieu_nhap, trang_thai)
                    VALUES (?, ?, ?, 'Trong_kho')
                    """,
                    imeiRows
            );
        }

        if (congNo.signum() > 0) {
            jdbcTemplate.update(
                    """
                    UPDATE nha_cung_cap
                    SET cong_no = COALESCE(cong_no, 0) + ?
                    WHERE ma_nha_cung_cap = ?
                    """,
                    congNo,
                    request.maNhaCungCap().trim()
            );
        }

        Map<String, Object> created = new LinkedHashMap<>();
        created.put("maPhieuNhap", request.maPhieuNhap().trim());
        created.put("maNhaCungCap", request.maNhaCungCap().trim());
        created.put("maNhanVien", request.maNhanVien().trim());
        created.put("tongTien", tongTien);
        created.put("daThanhToan", daThanhToan);
        created.put("congNoConLai", congNo);
        created.put("trangThai", "Hoan_thanh");
        return created;
    }

    private BigDecimal validateAndCalculateTotal(PurchaseOrderRequest request) {
        if (request == null
                || !hasText(request.maPhieuNhap())
                || request.maPhieuNhap().trim().length() > 30
                || !hasText(request.maNhaCungCap())
                || !hasText(request.maNhanVien())
                || request.items() == null
                || request.items().isEmpty()) {
            throw new PurchaseOrderValidationException("Thông tin phiếu nhập chưa đầy đủ.");
        }

        BigDecimal paid = request.daThanhToan() == null
                ? BigDecimal.ZERO
                : request.daThanhToan();
        if (paid.signum() < 0) {
            throw new PurchaseOrderValidationException("Số tiền đã thanh toán không được âm.");
        }

        BigDecimal total = BigDecimal.ZERO;
        for (PurchaseOrderItemRequest item : request.items()) {
            if (item == null
                    || !hasText(item.maSanPham())
                    || item.soLuong() == null
                    || item.soLuong() <= 0
                    || item.donGiaNhap() == null
                    || item.donGiaNhap().signum() < 0
                    || item.imeis() == null
                    || item.imeis().size() != item.soLuong()) {
                throw new PurchaseOrderValidationException("Thông tin sản phẩm hoặc số lượng IMEI không hợp lệ.");
            }

            for (String imei : item.imeis()) {
                if (imei == null || !imei.trim().matches("\\d{15}")) {
                    throw new PurchaseOrderValidationException("Mỗi IMEI phải gồm đúng 15 chữ số.");
                }
            }
            total = total.add(item.donGiaNhap().multiply(BigDecimal.valueOf(item.soLuong())));
        }

        if (paid.compareTo(total) > 0) {
            throw new PurchaseOrderValidationException(
                    "Số tiền đã thanh toán không được lớn hơn tổng tiền phiếu nhập."
            );
        }
        return total;
    }

    private void requireReference(String sql, String id, String message) {
        Integer count = jdbcTemplate.queryForObject(sql, Integer.class, id.trim());
        if (count == null || count == 0) {
            throw new PurchaseOrderValidationException(message);
        }
    }

    private boolean isGeneratedColumn(String tableName, String columnName) {
        Boolean generated = jdbcTemplate.execute((ConnectionCallback<Boolean>) connection -> {
            DatabaseMetaData metadata = connection.getMetaData();
            try (ResultSet columns = metadata.getColumns(connection.getCatalog(), null, "%", "%")) {
                while (columns.next()) {
                    if (tableName.equalsIgnoreCase(columns.getString("TABLE_NAME"))
                            && columnName.equalsIgnoreCase(columns.getString("COLUMN_NAME"))) {
                        return "YES".equalsIgnoreCase(columns.getString("IS_GENERATEDCOLUMN"));
                    }
                }
            }
            throw new IllegalStateException(
                    "Không tìm thấy cột " + tableName + "." + columnName + " trong database."
            );
        });
        return Boolean.TRUE.equals(generated);
    }

    private Map<String, Object> mapPhieuNhap(java.sql.ResultSet rs) throws java.sql.SQLException {
        Map<String, Object> order = new LinkedHashMap<>();
        order.put("maPhieuNhap", rs.getString("ma_phieu_nhap"));
        order.put("maNhaCungCap", rs.getString("ma_nha_cung_cap"));
        order.put("maNhanVien", rs.getString("ma_nhan_vien"));
        order.put("ngayNhap", rs.getTimestamp("ngay_nhap"));
        order.put("tongTien", rs.getBigDecimal("tong_tien"));
        order.put("daThanhToan", rs.getBigDecimal("da_thanh_toan"));
        order.put("congNoConLai", rs.getBigDecimal("cong_no_con_lai"));
        order.put("trangThai", rs.getString("trang_thai"));
        order.put("ghiChu", rs.getString("ghi_chu"));
        return order;
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
