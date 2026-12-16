package com.aquasuite.ims.repository.catalog;

import com.aquasuite.ims.entity.catalog.Product;
import com.aquasuite.ims.entity.catalog.ProductImage;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.query.QueryUtils;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class ProductRepositoryImpl implements ProductRepositoryCustom {

    private final EntityManager entityManager;

    @Override
    public Page<Product> findAll(Specification<Product> spec, Pageable pageable) {
        CriteriaBuilder cb = entityManager.getCriteriaBuilder();
        CriteriaQuery<Product> query = cb.createQuery(Product.class);
        Root<Product> root = query.from(Product.class);

        if (spec != null) {
            Predicate predicate = spec.toPredicate(root, query, cb);
            if (predicate != null) {
                query.where(predicate);
            }
        }

        List<Order> orders = new ArrayList<>();
        orders.add(cb.asc(buildHasImageRankExpression(root, query, cb)));

        Sort sort = pageable != null ? pageable.getSort() : Sort.unsorted();
        if (sort.isSorted()) {
            orders.addAll(QueryUtils.toOrders(sort, root, cb));
        }
        query.orderBy(orders);

        TypedQuery<Product> typedQuery = entityManager.createQuery(query);
        if (pageable == null || pageable.isUnpaged()) {
            return new PageImpl<>(typedQuery.getResultList());
        }

        typedQuery.setFirstResult((int) pageable.getOffset());
        typedQuery.setMaxResults(pageable.getPageSize());
        List<Product> content = typedQuery.getResultList();

        long total = executeCountQuery(spec, cb);
        return new PageImpl<>(content, pageable, total);
    }

    private Expression<Integer> buildHasImageRankExpression(
            Root<Product> root,
            CriteriaQuery<?> query,
            CriteriaBuilder cb) {
        Subquery<UUID> imageSubquery = query.subquery(UUID.class);
        Root<ProductImage> imageRoot = imageSubquery.from(ProductImage.class);
        imageSubquery.select(imageRoot.get("imageId"))
                .where(
                        cb.equal(imageRoot.get("productId"), root.get("productId")),
                        cb.isNotNull(imageRoot.get("imageUrl")),
                        cb.notEqual(cb.trim(imageRoot.get("imageUrl")), "")
                );
        return cb.<Integer>selectCase()
                .when(cb.exists(imageSubquery), 0)
                .otherwise(1);
    }

    private long executeCountQuery(Specification<Product> spec, CriteriaBuilder cb) {
        CriteriaQuery<Long> countQuery = cb.createQuery(Long.class);
        Root<Product> countRoot = countQuery.from(Product.class);
        if (spec != null) {
            Predicate countPredicate = spec.toPredicate(countRoot, countQuery, cb);
            if (countPredicate != null) {
                countQuery.where(countPredicate);
            }
        }
        countQuery.select(countQuery.isDistinct() ? cb.countDistinct(countRoot) : cb.count(countRoot));
        return entityManager.createQuery(countQuery).getSingleResult();
    }
}
