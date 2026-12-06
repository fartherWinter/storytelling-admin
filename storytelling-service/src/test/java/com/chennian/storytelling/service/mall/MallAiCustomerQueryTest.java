package com.chennian.storytelling.service.mall;

import com.chennian.storytelling.dao.MallAiCustomerServiceMapper;
import com.chennian.storytelling.dao.MallAiKnowledgeBaseMapper;
import com.chennian.storytelling.service.mall.Impl.MallAiCustomerServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class MallAiCustomerQueryTest {
    private final MallAiCustomerServiceImpl service = new MallAiCustomerServiceImpl();

    @Test
    void statisticsUsesInclusiveDatesAndReturnsActualAggregate() {
        MallAiCustomerServiceMapper mapper = mock(MallAiCustomerServiceMapper.class);
        ReflectionTestUtils.setField(service, "aiCustomerServiceMapper", mapper);
        var start = LocalDate.of(2026, 12, 1).atStartOfDay();
        var end = LocalDate.of(2026, 12, 6).atStartOfDay();
        Map<String, Object> statistics = Map.of("total", 7L);
        when(mapper.getSessionStatistics(start, end)).thenReturn(statistics);
        assertSame(statistics, service.getSessionStatistics("2026-12-01", "2026-12-05"));
        verify(mapper).getSessionStatistics(start, end);
    }

    @Test
    void rejectsReversedDateRange() {
        assertThrows(IllegalArgumentException.class,
                () -> service.getSessionStatistics("2026-12-06", "2026-12-05"));
    }

    @Test
    void nullSessionTypeHasDefaultQuickReplies() {
        assertFalse(service.getQuickReplies(null).isEmpty());
    }

    @Test
    void searchesThroughExistingKnowledgeMapper() {
        MallAiKnowledgeBaseMapper mapper = mock(MallAiKnowledgeBaseMapper.class);
        ReflectionTestUtils.setField(service, "aiKnowledgeBaseMapper", mapper);
        when(mapper.selectList(any())).thenReturn(List.of());
        assertEquals(List.of(), service.searchKnowledge("delivery", "2", 10));
        verify(mapper).selectList(any());
    }

    @Test
    void rejectsEmptyKnowledgeSearch() {
        assertThrows(IllegalArgumentException.class, () -> service.searchKnowledge(" ", null, 10));
    }
}
