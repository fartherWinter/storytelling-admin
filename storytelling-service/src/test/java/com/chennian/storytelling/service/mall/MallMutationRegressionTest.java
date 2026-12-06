package com.chennian.storytelling.service.mall;

import com.chennian.storytelling.bean.model.mall.MallProductReview;
import com.chennian.storytelling.bean.model.mall.MallProductSku;
import com.chennian.storytelling.dao.mapper.mall.MallProductReviewMapper;
import com.chennian.storytelling.dao.mapper.mall.MallProductSkuMapper;
import com.chennian.storytelling.service.mall.Impl.MallProductReviewServiceImpl;
import com.chennian.storytelling.service.mall.Impl.MallProductSkuServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class MallMutationRegressionTest {
    @Test
    void skuRejectsNegativeStockAndSelfCopy() {
        var service = new MallProductSkuServiceImpl();
        assertThrows(IllegalArgumentException.class,
                () -> service.updateSkuStock(1L, -1, "out", null, "admin"));
        assertThrows(RuntimeException.class, () -> service.copySkuConfig(1L, 1L));
    }

    @Test
    void foreignSkuCannotClearOtherProductDefaults() {
        var service = new MallProductSkuServiceImpl();
        var mapper = mock(MallProductSkuMapper.class);
        ReflectionTestUtils.setField(service, "baseMapper", mapper);
        ReflectionTestUtils.setField(service, "mallProductSkuMapper", mapper);
        var sku = new MallProductSku();
        sku.setProductId(2L);
        when(mapper.selectById(10L)).thenReturn(sku);
        assertThrows(RuntimeException.class, () -> service.setDefaultSku(1L, 10L));
        verify(mapper, never()).clearDefaultSkuByProductId(anyLong());
    }

    @Test
    void duplicateLikeDoesNotIncreaseCount() {
        var mapper = mock(MallProductReviewMapper.class);
        var service = reviewService(mapper);
        when(mapper.checkUserLiked(1L, 2L)).thenReturn(true);
        assertThrows(RuntimeException.class, () -> service.likeReview(1L, 2L));
        verify(mapper, never()).insertUserLike(anyLong(), anyLong());
        verify(mapper, never()).updateLikeCount(anyLong(), anyInt());
    }

    @Test
    void failedLikeCountThrowsForTransactionRollback() {
        var mapper = mock(MallProductReviewMapper.class);
        var service = reviewService(mapper);
        when(mapper.selectById(1L)).thenReturn(new MallProductReview());
        when(mapper.insertUserLike(1L, 2L)).thenReturn(1);
        when(mapper.updateLikeCount(1L, 1)).thenReturn(0);
        assertThrows(RuntimeException.class, () -> service.likeReview(1L, 2L));
    }

    @Test
    void absentLikeDoesNotDecreaseCount() {
        var mapper = mock(MallProductReviewMapper.class);
        assertFalse(reviewService(mapper).unlikeReview(1L, 2L));
        verify(mapper, never()).updateLikeCount(anyLong(), anyInt());
    }

    private MallProductReviewServiceImpl reviewService(MallProductReviewMapper mapper) {
        var service = new MallProductReviewServiceImpl();
        ReflectionTestUtils.setField(service, "baseMapper", mapper);
        ReflectionTestUtils.setField(service, "mallProductReviewMapper", mapper);
        return service;
    }
}
