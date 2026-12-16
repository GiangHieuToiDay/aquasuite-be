package com.aquasuite.ims.repository.catalog;

import com.aquasuite.ims.entity.catalog.Product;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;

public interface ProductRepositoryCustom {

    Page<Product> findAll(Specification<Product> spec, Pageable pageable);
}
