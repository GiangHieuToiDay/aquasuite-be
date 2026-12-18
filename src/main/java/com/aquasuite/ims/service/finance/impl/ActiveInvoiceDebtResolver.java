package com.aquasuite.ims.service.finance.impl;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Resolves effective receivable totals across active issued invoices on non-cancelled orders:
 * supersedes original invoices that have an active REPLACEMENT invoice and folds signed ADJUSTMENT
 * deltas (positive or negative) onto their target root invoice instead of clamping or double-counting.
 */
final class ActiveInvoiceDebtResolver {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    record Entry(UUID invoiceId, String invoiceType, UUID originalInvoiceId, BigDecimal totalAmount) {}

    private ActiveInvoiceDebtResolver() {}

    static Map<UUID, BigDecimal> resolveEffectiveTotals(Collection<Entry> entries) {
        if (entries == null || entries.isEmpty()) {
            return Map.of();
        }

        Map<UUID, Entry> byId = new HashMap<>(entries.size());
        Set<UUID> replacedIds = new HashSet<>();
        for (Entry entry : entries) {
            if (entry == null || entry.invoiceId() == null) {
                continue;
            }
            byId.put(entry.invoiceId(), entry);
            if ("REPLACEMENT".equalsIgnoreCase(entry.invoiceType()) && entry.originalInvoiceId() != null) {
                replacedIds.add(entry.originalInvoiceId());
            }
        }

        Map<UUID, BigDecimal> effectiveTotals = new LinkedHashMap<>();
        for (Entry entry : entries) {
            if (entry == null || entry.invoiceId() == null || replacedIds.contains(entry.invoiceId())) {
                continue;
            }
            if (!"ADJUSTMENT".equalsIgnoreCase(entry.invoiceType())) {
                effectiveTotals.put(entry.invoiceId(), amount(entry.totalAmount()));
            }
        }

        for (Entry entry : entries) {
            if (entry == null || entry.invoiceId() == null || replacedIds.contains(entry.invoiceId())) {
                continue;
            }
            if (!"ADJUSTMENT".equalsIgnoreCase(entry.invoiceType())) {
                continue;
            }
            UUID targetId = resolveRootInvoiceId(entry, byId);
            if (targetId != null && effectiveTotals.containsKey(targetId)) {
                effectiveTotals.merge(targetId, amount(entry.totalAmount()), BigDecimal::add);
            } else if (entry.originalInvoiceId() == null) {
                effectiveTotals.put(entry.invoiceId(), amount(entry.totalAmount()));
            }
        }

        effectiveTotals.replaceAll((id, total) -> total.max(ZERO));
        return effectiveTotals;
    }

    private static UUID resolveRootInvoiceId(Entry adjustment, Map<UUID, Entry> byId) {
        UUID currentId = adjustment.originalInvoiceId();
        Set<UUID> visited = new HashSet<>();
        visited.add(adjustment.invoiceId());
        while (currentId != null && visited.add(currentId)) {
            Entry target = byId.get(currentId);
            if (target == null || !"ADJUSTMENT".equalsIgnoreCase(target.invoiceType())) {
                return currentId;
            }
            currentId = target.originalInvoiceId();
        }
        return null;
    }

    private static BigDecimal amount(BigDecimal value) {
        return value == null ? ZERO : value;
    }
}
