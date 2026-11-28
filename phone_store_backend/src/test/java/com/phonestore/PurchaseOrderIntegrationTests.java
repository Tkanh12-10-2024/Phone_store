package com.phonestore;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.Rollback;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Rollback
class PurchaseOrderIntegrationTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void receivingPurchaseOrderAddsItsImeisToPosStock() throws Exception {
        int stockBefore = posStock("SP_SS_S24U_256AM");
        String purchaseOrderId = "PN_T_" + UUID.randomUUID().toString().replace("-", "").substring(0, 20);
        String imei = Long.toString(ThreadLocalRandom.current()
                .nextLong(100_000_000_000_000L, 1_000_000_000_000_000L));
        Map<String, Object> payload = Map.of(
                "maPhieuNhap", purchaseOrderId,
                "maNhaCungCap", "NCC01",
                "maNhanVien", "NV004",
                "daThanhToan", 0,
                "items", List.of(Map.of(
                        "maSanPham", "SP_SS_S24U_256AM",
                        "soLuong", 1,
                        "donGiaNhap", 24_000_000,
                        "imeis", List.of(imei)
                ))
        );

        mockMvc.perform(post("/api/purchase-orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isCreated());

        assertEquals(stockBefore + 1, posStock("SP_SS_S24U_256AM"));

        JsonNode detail = objectMapper.readTree(mockMvc.perform(get("/api/purchase-orders/" + purchaseOrderId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertEquals(purchaseOrderId, detail.get("purchaseOrder").get("maPhieuNhap").asText());
        assertEquals(1, detail.get("items").get(0).get("detail").get("soLuong").asInt());
        assertEquals(24_000_000, detail.get("items").get(0).get("detail").get("thanhTien").asLong());
        assertEquals(imei, detail.get("items").get(0).get("imeis").get(0).asText());
    }

    @Test
    void receivingRejectsQuantityWithoutMatchingImeis() throws Exception {
        int stockBefore = posStock("SP_SS_S24U_256AM");
        Map<String, Object> payload = Map.of(
                "maPhieuNhap", "PN_INVALID_" + UUID.randomUUID().toString().substring(0, 8),
                "maNhaCungCap", "NCC01",
                "maNhanVien", "NV004",
                "daThanhToan", 0,
                "items", List.of(Map.of(
                        "maSanPham", "SP_SS_S24U_256AM",
                        "soLuong", 2,
                        "donGiaNhap", 24_000_000,
                        "imeis", List.of("123456789012345")
                ))
        );

        mockMvc.perform(post("/api/purchase-orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(payload)))
                .andExpect(status().isBadRequest());

        assertEquals(stockBefore, posStock("SP_SS_S24U_256AM"));
    }

    private int posStock(String productId) throws Exception {
        JsonNode products = objectMapper.readTree(mockMvc.perform(get("/api/pos/products"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        for (JsonNode product : products) {
            if (productId.equals(product.get("maSanPham").asText())) {
                return product.get("soLuongTon").asInt();
            }
        }
        throw new AssertionError("POS catalog does not contain " + productId);
    }
}
