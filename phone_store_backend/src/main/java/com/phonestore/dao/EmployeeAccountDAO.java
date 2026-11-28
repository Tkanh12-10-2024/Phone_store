package com.phonestore.dao;

import com.phonestore.dto.employee.EmployeeAccountRequest;
import com.phonestore.dto.employee.EmployeeAccountResponse;
import com.phonestore.dto.employee.EmployeeValidationException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.Types;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;

@Repository
public class EmployeeAccountDAO {

    // The employee status column is numeric in some MySQL schemas and enum-like in others.
    private static final String SELECT_EMPLOYEES = """
            SELECT nv.ma_nhan_vien,
                   nv.ho_ten,
                   nv.so_dien_thoai,
                   tk.ten_dang_nhap,
                   vt.ten_vai_tro,
                   CASE
                       WHEN LOWER(CONCAT(nv.trang_thai, '')) IN ('1', 'true', 'dang_lam_viec')
                        AND tk.trang_thai = 'Hoat_dong' THEN 1
                       ELSE 0
                   END AS active
            FROM nhan_vien nv
            JOIN tai_khoan tk ON tk.ma_nhan_vien = nv.ma_nhan_vien
            JOIN vai_tro vt ON vt.ma_vai_tro = tk.ma_vai_tro
            """;

    private final JdbcTemplate jdbcTemplate;

    public EmployeeAccountDAO(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<EmployeeAccountResponse> layDanhSach() {
        return jdbcTemplate.query(
                SELECT_EMPLOYEES + " ORDER BY nv.ho_ten, nv.ma_nhan_vien",
                (rs, rowNum) -> taoResponse(
                        rs.getString("ma_nhan_vien"),
                        rs.getString("ho_ten"),
                        rs.getString("so_dien_thoai"),
                        rs.getString("ten_dang_nhap"),
                        rs.getString("ten_vai_tro"),
                        rs.getInt("active")
                )
        );
    }

    public EmployeeAccountResponse timTheoMa(String id) {
        List<EmployeeAccountResponse> result = jdbcTemplate.query(
                SELECT_EMPLOYEES + " WHERE nv.ma_nhan_vien = ?",
                (rs, rowNum) -> taoResponse(
                        rs.getString("ma_nhan_vien"),
                        rs.getString("ho_ten"),
                        rs.getString("so_dien_thoai"),
                        rs.getString("ten_dang_nhap"),
                        rs.getString("ten_vai_tro"),
                        rs.getInt("active")
                ),
                id
        );

        if (result.isEmpty()) {
            throw new NoSuchElementException("Không tìm thấy nhân viên.");
        }

        return result.get(0);
    }

    @Transactional(rollbackFor = Exception.class)
    public EmployeeAccountResponse taoMoi(EmployeeAccountRequest request) {
        String id = batBuoc(request.getId(), "Mã nhân viên");
        String fullName = batBuoc(request.getFullName(), "Họ tên");
        String phone = batBuoc(request.getPhone(), "Số điện thoại");
        String username = batBuoc(request.getUsername(), "Tên đăng nhập");
        String password = batBuoc(request.getPassword(), "Mật khẩu");
        String role = chuanHoaRole(request.getRole());
        int roleId = timMaVaiTro(role);

        if (id.length() > 20 || phone.length() > 15 || username.length() > 50
                || fullName.length() > 100) {
            throw new EmployeeValidationException("Thông tin nhân viên vượt quá độ dài cho phép.");
        }

        kiemTraMaNhanVienChuaTonTai(id);
        kiemTraTenDangNhapChuaTonTai(username, null);

        List<String> employeeColumns = new ArrayList<>(List.of(
                "ma_nhan_vien", "ho_ten", "so_dien_thoai", "chuc_vu", "trang_thai"
        ));
        List<Object> employeeValues = new ArrayList<>(List.of(
                id,
                fullName,
                phone,
                tenChucVu(role),
                giaTriTrangThaiNhanVien(true)
        ));
        if (nhanVienCoCot("ten_dang_nhap")) {
            employeeColumns.add("ten_dang_nhap");
            employeeValues.add(username);
        }
        if (nhanVienCoCot("mat_khau")) {
            employeeColumns.add("mat_khau");
            employeeValues.add(password);
        }
        String employeeInsert = "INSERT INTO nhan_vien ("
                + String.join(", ", employeeColumns)
                + ") VALUES ("
                + String.join(", ", employeeColumns.stream().map(column -> "?").toList())
                + ")";
        jdbcTemplate.update(employeeInsert, employeeValues.toArray());

        jdbcTemplate.update(
                """
                INSERT INTO tai_khoan (
                    ma_nhan_vien, ten_dang_nhap, mat_khau,
                    ma_vai_tro, trang_thai
                )
                VALUES (?, ?, ?, ?, 'Hoat_dong')
                """,
                id,
                username,
                password,
                roleId
        );

        return timTheoMa(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public EmployeeAccountResponse capNhat(String id, EmployeeAccountRequest request) {
        String fullName = batBuoc(request.getFullName(), "Họ tên");
        String phone = batBuoc(request.getPhone(), "Số điện thoại");
        String username = batBuoc(request.getUsername(), "Tên đăng nhập");
        String role = chuanHoaRole(request.getRole());
        int roleId = timMaVaiTro(role);
        int active = request.getActive() == null ? 1 : request.getActive();

        if (fullName.length() > 100 || phone.length() > 15 || username.length() > 50) {
            throw new EmployeeValidationException("Thông tin nhân viên vượt quá độ dài cho phép.");
        }
        if (active != 0 && active != 1) {
            throw new EmployeeValidationException("Trạng thái tài khoản không hợp lệ.");
        }
        Object employeeStatus = giaTriTrangThaiNhanVien(active == 1);

        timTheoMa(id);
        kiemTraTenDangNhapChuaTonTai(username, id);

        jdbcTemplate.update(
                """
                UPDATE nhan_vien
                SET ho_ten = ?, so_dien_thoai = ?, chuc_vu = ?,
                    trang_thai = ?
                WHERE ma_nhan_vien = ?
                """,
                fullName,
                phone,
                tenChucVu(role),
                employeeStatus,
                id
        );

        if (request.getPassword() == null || request.getPassword().isBlank()) {
            jdbcTemplate.update(
                    """
                    UPDATE tai_khoan
                    SET ten_dang_nhap = ?, ma_vai_tro = ?, trang_thai = ?
                    WHERE ma_nhan_vien = ?
                    """,
                    username,
                    roleId,
                    active == 1 ? "Hoat_dong" : "Bi_khoa",
                    id
            );
        } else {
            jdbcTemplate.update(
                    """
                    UPDATE tai_khoan
                    SET ten_dang_nhap = ?, mat_khau = ?, ma_vai_tro = ?,
                        trang_thai = ?
                    WHERE ma_nhan_vien = ?
                    """,
                    username,
                    request.getPassword(),
                    roleId,
                    active == 1 ? "Hoat_dong" : "Bi_khoa",
                    id
            );
        }

        return timTheoMa(id);
    }

    @Transactional(rollbackFor = Exception.class)
    public void xoa(String id) {
        timTheoMa(id);
        jdbcTemplate.update(
                "UPDATE tai_khoan SET trang_thai = 'Bi_khoa' WHERE ma_nhan_vien = ?",
                id
        );
        jdbcTemplate.update(
                "UPDATE nhan_vien SET trang_thai = ? WHERE ma_nhan_vien = ?",
                giaTriTrangThaiNhanVien(false),
                id
        );
    }

    // Chọn giá trị trạng thái đúng với kiểu cột trong schema đang kết nối.
    private Object giaTriTrangThaiNhanVien(boolean active) {
        boolean numericStatus = Boolean.TRUE.equals(jdbcTemplate.execute(
                (ConnectionCallback<Boolean>) connection -> {
                    try (ResultSet columns = connection.getMetaData().getColumns(
                            connection.getCatalog(), null, "%", "%"
                    )) {
                        while (columns.next()) {
                            if ("nhan_vien".equalsIgnoreCase(columns.getString("TABLE_NAME"))
                                    && "trang_thai".equalsIgnoreCase(columns.getString("COLUMN_NAME"))) {
                                return switch (columns.getInt("DATA_TYPE")) {
                                    case Types.BIT, Types.TINYINT, Types.SMALLINT, Types.INTEGER,
                                         Types.BIGINT, Types.NUMERIC, Types.DECIMAL -> true;
                                    default -> false;
                                };
                            }
                        }
                    }
                    throw new IllegalStateException("Không tìm thấy cột nhan_vien.trang_thai.");
                }
        ));
        if (numericStatus) {
            return active ? 1 : 0;
        }
        return active ? "Dang_lam_viec" : "Da_nghi_viec";
    }

    private boolean nhanVienCoCot(String columnName) {
        return Boolean.TRUE.equals(jdbcTemplate.execute(
                (ConnectionCallback<Boolean>) connection -> {
                    try (ResultSet columns = connection.getMetaData().getColumns(
                            connection.getCatalog(), null, "%", columnName
                    )) {
                        while (columns.next()) {
                            if ("nhan_vien".equalsIgnoreCase(columns.getString("TABLE_NAME"))
                                    && columnName.equalsIgnoreCase(columns.getString("COLUMN_NAME"))) {
                                return true;
                            }
                        }
                    }
                    return false;
                }
        ));
    }

    private EmployeeAccountResponse taoResponse(
            String id,
            String fullName,
            String phone,
            String username,
            String databaseRole,
            int active
    ) {
        return new EmployeeAccountResponse(
                id,
                fullName,
                phone,
                username,
                hienThiRole(databaseRole),
                active
        );
    }

    private String hienThiRole(String databaseRole) {
        String role = maHoaRole(databaseRole);
        return role == null ? databaseRole : role;
    }

    private int timMaVaiTro(String role) {
        Integer roleId = jdbcTemplate.query(
                "SELECT ma_vai_tro, ten_vai_tro FROM vai_tro ORDER BY ma_vai_tro",
                rs -> {
                    while (rs.next()) {
                        if (role.equals(maHoaRole(rs.getString("ten_vai_tro")))) {
                            return rs.getInt("ma_vai_tro");
                        }
                    }
                    return null;
                }
        );
        if (roleId == null) {
            throw new IllegalStateException("Cơ sở dữ liệu chưa khai báo vai trò nhân viên phù hợp.");
        }
        return roleId;
    }

    private String tenChucVu(String role) {
        return switch (role) {
            case "ADMIN" -> "Quản trị viên";
            case "QUAN_LY" -> "Quản lý cửa hàng";
            case "NHAN_VIEN_KHO" -> "Nhân viên kho";
            case "KY_THUAT_VIEN" -> "Kỹ thuật viên";
            default -> "Nhân viên bán hàng";
        };
    }

    private String chuanHoaRole(String role) {
        if (role == null) {
            throw new EmployeeValidationException("Chức vụ không hợp lệ.");
        }
        String normalized = maHoaRole(role);
        if (normalized == null) {
            throw new EmployeeValidationException("Chức vụ không hợp lệ.");
        }
        return normalized;
    }

    private String maHoaRole(String role) {
        if (role == null || role.isBlank()) {
            return null;
        }
        String normalized = Normalizer.normalize(
                        role.trim().toLowerCase(Locale.ROOT),
                        Normalizer.Form.NFD
                )
                .replaceAll("\\p{M}+", "")
                .replace("đ", "d")
                .replaceAll("[^a-z0-9]", "");

        if (normalized.startsWith("admin") || normalized.startsWith("quantrivien")) {
            return "ADMIN";
        }
        if (normalized.startsWith("quanly") || normalized.startsWith("manager")) {
            return "QUAN_LY";
        }
        if (normalized.contains("nhanvienkho") || normalized.contains("warehouse")) {
            return "NHAN_VIEN_KHO";
        }
        if (normalized.contains("kythuatvien") || normalized.contains("technician")) {
            return "KY_THUAT_VIEN";
        }
        if (normalized.contains("nhanvienbanhang")
                || normalized.equals("nhanvien")
                || normalized.equals("banhang")
                || normalized.equals("sales")) {
            return "NHAN_VIEN";
        }
        return null;
    }

    private String batBuoc(String value, String tenTruong) {
        if (value == null || value.isBlank()) {
            throw new EmployeeValidationException(tenTruong + " không được để trống.");
        }
        return value.trim();
    }

    private void kiemTraMaNhanVienChuaTonTai(String id) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM nhan_vien WHERE ma_nhan_vien = ?",
                Integer.class,
                id
        );
        if (count != null && count > 0) {
            throw new EmployeeValidationException("Mã nhân viên đã tồn tại.");
        }
    }

    private void kiemTraTenDangNhapChuaTonTai(String username, String excludeId) {
        String sql = "SELECT COUNT(*) FROM tai_khoan WHERE LOWER(ten_dang_nhap) = LOWER(?)"
                + (excludeId == null ? "" : " AND ma_nhan_vien <> ?");
        Integer count = excludeId == null
                ? jdbcTemplate.queryForObject(sql, Integer.class, username)
                : jdbcTemplate.queryForObject(sql, Integer.class, username, excludeId);
        if (count != null && count > 0) {
            throw new EmployeeValidationException("Tên đăng nhập đã được sử dụng.");
        }
    }
}
