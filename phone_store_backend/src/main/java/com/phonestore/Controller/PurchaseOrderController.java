package com.phonestore.controller;

import com.phonestore.dao.PurchaseOrderDAO;
import com.phonestore.dto.imports.PurchaseOrderRequest;
import com.phonestore.dto.imports.PurchaseOrderValidationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;
import java.util.NoSuchElementException;

@RestController
@RequestMapping("/api")
public class PurchaseOrderController {

    private static final Logger log = LoggerFactory.getLogger(PurchaseOrderController.class);

    private final PurchaseOrderDAO purchaseOrderDAO;

    public PurchaseOrderController(PurchaseOrderDAO purchaseOrderDAO) {
        this.purchaseOrderDAO = purchaseOrderDAO;
    }

    @GetMapping("/suppliers")
    public ResponseEntity<?> layDanhSachNhaCungCap() {
        try {
            return ResponseEntity.ok(purchaseOrderDAO.layDanhSachNhaCungCap());
        } catch (Exception e) {
            return loiServer("Không thể tải danh sách nhà cung cấp.", e);
        }
    }

    @GetMapping("/purchase-orders")
    public ResponseEntity<?> layDanhSachPhieuNhap() {
        try {
            return ResponseEntity.ok(purchaseOrderDAO.layDanhSachPhieuNhap());
        } catch (Exception e) {
            return loiServer("Không thể tải danh sách phiếu nhập.", e);
        }
    }

    @GetMapping("/purchase-orders/{id}")
    public ResponseEntity<?> layChiTietPhieuNhap(@PathVariable String id) {
        try {
            return ResponseEntity.ok(purchaseOrderDAO.layChiTietPhieuNhap(id));
        } catch (NoSuchElementException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(error(e.getMessage()));
        } catch (Exception e) {
            return loiServer("Không thể tải chi tiết phiếu nhập.", e);
        }
    }

    @PostMapping("/purchase-orders")
    public ResponseEntity<?> taoPhieuNhap(@RequestBody PurchaseOrderRequest request) {
        try {
            return ResponseEntity.status(HttpStatus.CREATED)
                    .body(purchaseOrderDAO.taoPhieuNhap(request));
        } catch (PurchaseOrderValidationException e) {
            return ResponseEntity.badRequest().body(error(e.getMessage()));
        } catch (DataIntegrityViolationException e) {
            log.warn("Phiếu nhập vi phạm ràng buộc dữ liệu.", e);
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(error("Mã phiếu nhập hoặc IMEI đã tồn tại, hoặc dữ liệu tham chiếu không hợp lệ."));
        } catch (Exception e) {
            return loiServer("Không thể tạo phiếu nhập.", e);
        }
    }

    private ResponseEntity<Map<String, Object>> loiServer(String message, Exception exception) {
        log.error(message, exception);
        return ResponseEntity.internalServerError().body(error(message));
    }

    private Map<String, Object> error(String message) {
        Map<String, Object> body = new HashMap<>();
        body.put("success", false);
        body.put("message", message);
        return body;
    }
}
