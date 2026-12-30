package com.chennian.storytelling.admin.commercial;

import com.chennian.storytelling.common.exception.ServiceException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static com.chennian.storytelling.admin.commercial.ProcurementController.*;
import static com.chennian.storytelling.admin.commercial.SalesController.*;
import static org.junit.jupiter.api.Assertions.*;

class CommercialTermsTest {
    @Test void splitMustExactlyCoverTheUnallocatedDemand() {
        checkSplit(List.of(new Split(1,60),new Split(2,40)),100);
        assertThrows(ServiceException.class,()->checkSplit(List.of(new Split(1,60),new Split(1,40)),100));
        assertThrows(ServiceException.class,()->checkSplit(List.of(new Split(1,60)),100));
        assertThrows(ServiceException.class,()->checkSplit(List.of(new Split(1,101)),100));
        assertThrows(ServiceException.class,()->checkSplit(List.of(new Split(1,1)),0));
    }

    @Test void noCentMayDisappearWhenDividingContractIntoInstallments() {
        LocalDate date=LocalDate.of(2026,12,30);
        var first=new Payment(date,new BigDecimal("1600.01"));
        var second=new Payment(date.plusMonths(1),new BigDecimal("3199.99"));
        validatePlan(List.of(first,second),new BigDecimal("4800"));
        assertThrows(ServiceException.class,()->validatePlan(List.of(first,second),new BigDecimal("4799.99")));
        assertThrows(ServiceException.class,()->validatePlan(List.of(first,first),new BigDecimal("3200.02")));
        assertThrows(ServiceException.class,()->validatePlan(List.of(new Payment(date,new BigDecimal("0.001"))),
                new BigDecimal("0.001")));
    }
}
