package com.ssay.paylab.payment.mapper;

import com.ssay.paylab.payment.domain.OrderLine;
import com.ssay.paylab.payment.domain.Payment;
import com.ssay.paylab.payment.service.model.PaymentView;
import org.mapstruct.Mapper;

import java.util.List;

/**
 * Domain → service read model. The domain uses fluent accessors (no getters, no framework),
 * so the mapping is spelled out here; MapStruct generates the Spring bean.
 */
@Mapper
public interface PaymentViewMapper {

    default PaymentView toView(Payment payment) {
        return new PaymentView(
                payment.id().value(),
                payment.merchantOrderRef(),
                payment.currency().getCurrencyCode(),
                payment.total().minorUnits(),
                payment.status().name(),
                toLineViews(payment.lines()),
                payment.createdAt(),
                payment.updatedAt());
    }

    default List<PaymentView.Line> toLineViews(List<OrderLine> lines) {
        return lines.stream()
                .map(l -> new PaymentView.Line(l.lineId(), l.lineRef(), l.sellerId(), l.amount().minorUnits(),
                        l.commissionCategory()))
                .toList();
    }
}
