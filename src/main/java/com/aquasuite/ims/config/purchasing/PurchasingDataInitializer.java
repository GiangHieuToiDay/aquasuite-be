package com.aquasuite.ims.config.purchasing;

import com.aquasuite.ims.entity.catalog.Product;
import com.aquasuite.ims.repository.catalog.ProductRepository;
import com.aquasuite.ims.entity.inventory.Supplier;
import com.aquasuite.ims.entity.inventory.SupplierProduct;
import com.aquasuite.ims.entity.inventory.SupplierProductId;
import com.aquasuite.ims.enums.inventory.SupplierStatus;
import com.aquasuite.ims.repository.inventory.SupplierProductRepository;
import com.aquasuite.ims.repository.inventory.SupplierRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Slf4j
@Component
@Order(10)
@RequiredArgsConstructor
public class PurchasingDataInitializer implements CommandLineRunner {

    private final SupplierRepository supplierRepository;
    private final SupplierProductRepository supplierProductRepository;
    private final ProductRepository productRepository;

    @Override
    @Transactional
    public void run(String... args) {
        List<Supplier> suppliers;
        if (supplierRepository.existsBySupplierCode("SUP-INAX-01")) {
            if (supplierProductRepository.count() > 0) {
                return;
            }
            suppliers = supplierRepository.findAll();
        } else {
            log.info("Initializing sample suppliers and supplier products...");

            Supplier inax = Supplier.builder()
                    .supplierCode("SUP-INAX-01")
                    .supplierName("Inax LIXIL Vietnam")
                    .contactName("Nguyễn Đức Thắng")
                    .phone("024 3863 6055")
                    .email("contact@lixil.com.vn")
                    .address("Tòa nhà LIXIL, 46 Bích Câu, Đống Đa, Hà Nội")
                    .taxCode("0100109923")
                    .status(SupplierStatus.ACTIVE)
                    .build();

            Supplier toto = Supplier.builder()
                    .supplierCode("SUP-TOTO-02")
                    .supplierName("TOTO Vietnam Co., Ltd")
                    .contactName("Trần Thanh Hà")
                    .phone("024 3771 4354")
                    .email("sales@toto.com.vn")
                    .address("Tầng 16, Tòa tháp Đông, Lotte Center Hanoi, Ba Đình, Hà Nội")
                    .taxCode("0101234567")
                    .status(SupplierStatus.ACTIVE)
                    .build();

            Supplier viglacera = Supplier.builder()
                    .supplierCode("SUP-VIG-03")
                    .supplierName("Tổng Công ty Viglacera - CTCP")
                    .contactName("Lê Văn Phúc")
                    .phone("024 3553 6660")
                    .email("kinhdoanh@viglacera.com.vn")
                    .address("Tòa nhà Viglacera, Số 1 Đại lộ Thăng Long, Mễ Trì, Nam Từ Liêm, Hà Nội")
                    .taxCode("0100110833")
                    .status(SupplierStatus.ACTIVE)
                    .build();

            suppliers = supplierRepository.saveAll(List.of(inax, toto, viglacera));
        }

        if (suppliers.isEmpty()) {
            return;
        }

        List<Product> products = productRepository.findAll();
        if (!products.isEmpty()) {
            for (int i = 0; i < products.size(); i++) {
                Product p = products.get(i);
                Supplier supp = resolvePreferredSupplier(p, suppliers, i);
                SupplierProduct sp = SupplierProduct.builder()
                        .id(SupplierProductId.builder()
                                .supplierId(supp.getSupplierId())
                                .productId(p.getProductId())
                                .build())
                        .supplierSku("SUP-" + p.getProductCode())
                        .lastSupplyPrice(new BigDecimal("1200000.00"))
                        .createdAt(Instant.now())
                        .build();
                supplierProductRepository.save(sp);
            }
        }

        log.info("Sample suppliers initialized successfully");
    }

    private Supplier resolvePreferredSupplier(Product product, List<Supplier> suppliers, int index) {
        String code = product.getProductCode() != null ? product.getProductCode().toUpperCase() : "";
        String name = product.getProductName() != null ? product.getProductName().toUpperCase() : "";
        String combined = code + " " + name;

        String targetCode = null;
        if (combined.contains("INAX")) {
            targetCode = "SUP-INAX-01";
        } else if (combined.contains("TOTO")) {
            targetCode = "SUP-TOTO-02";
        } else if (combined.contains("VIGLACERA")) {
            targetCode = "SUP-VIG-03";
        }

        if (targetCode != null) {
            for (Supplier supplier : suppliers) {
                if (targetCode.equalsIgnoreCase(supplier.getSupplierCode())) {
                    return supplier;
                }
            }
        }
        return suppliers.get(index % suppliers.size());
    }
}
