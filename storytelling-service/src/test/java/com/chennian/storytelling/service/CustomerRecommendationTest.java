package com.chennian.storytelling.service;

import com.chennian.storytelling.bean.model.Customer;
import com.chennian.storytelling.bean.model.Product;
import com.chennian.storytelling.bean.model.SalesOrder;
import com.chennian.storytelling.bean.model.SalesOrderItem;
import com.chennian.storytelling.dao.CustomerMapper;
import com.chennian.storytelling.dao.ProductMapper;
import com.chennian.storytelling.dao.SalesOrderItemMapper;
import com.chennian.storytelling.dao.SalesOrderMapper;
import com.chennian.storytelling.service.impl.CustomerServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class CustomerRecommendationTest {

    @Test
    void recommendationsUsePurchasedCategoriesAndExcludePurchasedProducts() {
        CustomerMapper customers = mock(CustomerMapper.class);
        SalesOrderMapper orders = mock(SalesOrderMapper.class);
        SalesOrderItemMapper items = mock(SalesOrderItemMapper.class);
        ProductMapper products = mock(ProductMapper.class);

        Customer customer = new Customer();
        customer.setCustomerId(7L);
        customer.setCustomerName("测试客户");
        when(customers.selectById(7L)).thenReturn(customer);

        SalesOrder order = new SalesOrder();
        order.setOrderId(10L);
        order.setCustomerId(7L);
        order.setStatus("3");
        when(orders.selectList(any())).thenReturn(List.of(order));

        SalesOrderItem purchased = new SalesOrderItem();
        purchased.setOrderId(10L);
        purchased.setProductId(100L);
        purchased.setQuantity(3);
        when(items.selectList(any())).thenReturn(List.of(purchased));

        Product purchasedProduct = product(100L, "已购产品", 9L, "10.00");
        when(products.selectById(100L)).thenReturn(purchasedProduct);
        Product sameCategory = product(200L, "同类产品", 9L, "20.00");
        Product otherCategory = product(300L, "其他产品", 8L, "30.00");
        when(products.selectList(any())).thenReturn(List.of(purchasedProduct, otherCategory, sameCategory));

        CustomerServiceImpl service = new CustomerServiceImpl();
        ReflectionTestUtils.setField(service, "baseMapper", customers);
        ReflectionTestUtils.setField(service, "salesOrderMapper", orders);
        ReflectionTestUtils.setField(service, "salesOrderItemMapper", items);
        ReflectionTestUtils.setField(service, "productMapper", products);

        Map<?, ?> result = (Map<?, ?>) service.getProductRecommendations(7L);
        assertEquals(7L, result.get("customerId"));
        List<?> recommendations = (List<?>) result.get("recommendations");
        assertNotNull(recommendations);
        assertEquals(2, recommendations.size());
        Map<?, ?> first = (Map<?, ?>) recommendations.get(0);
        assertEquals(200L, first.get("productId"));
        assertEquals(95, first.get("matchScore"));
        Map<?, ?> second = (Map<?, ?>) recommendations.get(1);
        assertEquals(300L, second.get("productId"));
        assertEquals(50, second.get("matchScore"));
    }

    private static Product product(Long id, String name, Long categoryId, String price) {
        Product product = new Product();
        product.setProductId(id);
        product.setProductName(name);
        product.setCategoryId(categoryId);
        product.setSalePrice(new BigDecimal(price));
        product.setStatus(1);
        return product;
    }
}
