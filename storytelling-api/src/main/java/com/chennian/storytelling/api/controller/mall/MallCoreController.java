package com.chennian.storytelling.api.controller.mall;

import com.chennian.storytelling.api.config.MallIdentity;
import com.chennian.storytelling.bean.model.mall.MallProduct;
import com.chennian.storytelling.bean.model.mall.MallProductFavorite;
import com.chennian.storytelling.bean.model.mall.MallProductReview;
import com.chennian.storytelling.bean.model.mall.MallProductSku;
import com.chennian.storytelling.common.exception.ServiceException;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.chennian.storytelling.common.utils.PageParam;
import com.chennian.storytelling.service.mall.MallCoreService;
import com.chennian.storytelling.service.mall.MallCoreService.PriceChange;
import com.chennian.storytelling.service.mall.MallCoreService.StockChange;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

import static com.chennian.storytelling.common.response.ServerResponseEntity.success;

@RestController
@Profile("mall-core")
@RequestMapping("/mall")
public class MallCoreController {
    @org.springframework.beans.factory.annotation.Value("${app.mall.simulate-payment:false}")
    private boolean simulatePayment;
    private final MallCoreService store;

    public MallCoreController(MallCoreService store) { this.store = store; }

    @GetMapping("/orders")
    public ServerResponseEntity<?> orders() { return success(store.orders(MallIdentity.userId())); }

    @PostMapping("/orders")
    public ServerResponseEntity<?> order(@RequestBody MallCoreService.Purchase input) {
        return success(store.place(MallIdentity.userId(), input));
    }

    @PostMapping("/orders/{id}/ship")
    public ServerResponseEntity<?> ship(@PathVariable long id) {
        MallIdentity.staff("*:*:*"); // Compatibility path for the original administrator-only API.
        return success(store.transition(id, null, MallCoreService.Step.SHIP));
    }

    @PostMapping("/orders/{id}/{action:cancel|simulate-payment|receive}")
    public ServerResponseEntity<?> change(@PathVariable long id, @PathVariable String action) {
        if ("simulate-payment".equals(action) && !simulatePayment) throw new ServiceException("当前环境不支持模拟支付");
        var step = switch (action) {
            case "cancel" -> MallCoreService.Step.CANCEL;
            case "simulate-payment" -> MallCoreService.Step.PAY;
            case "receive" -> MallCoreService.Step.RECEIVE;
            default -> throw new ServiceException("不支持的订单操作");
        };
        return success(store.transition(id, MallIdentity.userId(), step));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ServerResponseEntity<Void> invalidData() {
        return ServerResponseEntity.showFailMsg("数据重复或不符合约束");
    }

    @ExceptionHandler(ServiceException.class)
    public ServerResponseEntity<Void> businessError(ServiceException error) {
        return ServerResponseEntity.showFailMsg(error.getMessage());
    }

    @GetMapping({"/category/top", "/category/home"})
    public ServerResponseEntity<?> categories() { return success(store.categories()); }

    @GetMapping("/product/{id}")
    public ServerResponseEntity<?> product(@PathVariable("id") Long id) { return success(store.product(id)); }

    @PostMapping({"/product/page", "/product/search"})
    public ServerResponseEntity<?> products(@RequestBody(required = false) PageParam<MallProduct> page,
                                           @RequestParam(value="keyword", required=false) String keyword,
                                           @RequestParam(value="categoryId", required=false) Long categoryId) {
        return success(store.products(page, keyword, categoryId));
    }

    @PostMapping("/product/category/{id}")
    public ServerResponseEntity<?> byCategory(@PathVariable("id") Long id, @RequestBody(required=false) PageParam<MallProduct> page) {
        return success(store.products(page, "", id));
    }

    @PostMapping("/product")
    public ServerResponseEntity<Long> addProduct(@RequestBody MallProduct product) {
        MallIdentity.requireAdmin();
        return success(store.addProduct(product));
    }

    @GetMapping("/product-sku/product/{id}")
    public ServerResponseEntity<?> skus(@PathVariable("id") Long id) { return success(store.skus(id)); }

    @GetMapping("/product-sku/{id}")
    public ServerResponseEntity<?> sku(@PathVariable("id") Long id) {
        MallProductSku sku = store.sku(id);
        if (sku.getStatus() != 1) MallIdentity.requireAdmin();
        return success(sku);
    }

    @PostMapping("/product-sku")
    public ServerResponseEntity<Long> addSku(@RequestBody MallProductSku sku) {
        MallIdentity.requireAdmin();
        return success(store.addSku(sku));
    }

    @PostMapping("/product-sku/batch")
    public ServerResponseEntity<?> addSkus(@RequestBody List<MallProductSku> skus) {
        MallIdentity.requireAdmin();
        return success(store.addSkus(skus));
    }

    @PutMapping("/product-sku/{id}")
    public ServerResponseEntity<Void> updateSku(@PathVariable("id") Long id, @RequestBody MallProductSku sku) {
        MallIdentity.requireAdmin();
        store.updateSku(id, sku);
        return success();
    }

    @PutMapping("/product-sku/{id}/status")
    public ServerResponseEntity<Void> status(@PathVariable("id") Long id, @RequestParam("status") int status) {
        return statuses(List.of(id), status);
    }

    @PutMapping("/product-sku/batch/status")
    public ServerResponseEntity<Void> statuses(@RequestParam("skuIds") List<Long> ids, @RequestParam("status") int status) {
        MallIdentity.requireAdmin();
        store.setStatus(ids, status);
        return success();
    }

    @PutMapping("/product-sku/{id}/default")
    public ServerResponseEntity<Void> setDefault(@PathVariable("id") Long id) {
        MallIdentity.requireAdmin();
        store.setDefault(id);
        return success();
    }

    @PutMapping("/product-sku/{id}/price")
    public ServerResponseEntity<Void> price(@PathVariable("id") Long id,
            @RequestParam(value="marketPrice", required=false) BigDecimal marketPrice,
            @RequestParam(value="salePrice", required=false) BigDecimal salePrice,
            @RequestParam(value="costPrice", required=false) BigDecimal costPrice) {
        return prices(List.of(new PriceChange(id, marketPrice, salePrice, costPrice)));
    }

    @PutMapping("/product-sku/batch/price")
    public ServerResponseEntity<Void> prices(@RequestBody List<PriceChange> changes) {
        MallIdentity.requireAdmin();
        store.changePrice(changes);
        return success();
    }

    @PutMapping("/product-sku/{id}/stock")
    public ServerResponseEntity<Void> stock(@PathVariable("id") Long id,
                                            @RequestParam("stockQuantity") Integer amount,
                                            @RequestParam("operationType") String operation) {
        return stocks(List.of(new StockChange(id, amount, operation)));
    }

    @PutMapping("/product-sku/batch/stock")
    public ServerResponseEntity<Void> stocks(@RequestBody List<StockChange> changes) {
        MallIdentity.requireAdmin();
        store.changeStock(changes);
        return success();
    }

    private static Long owner(Long requested) {
        Long user = MallIdentity.userId();
        if (requested != null && !requested.equals(user)) throw new ServiceException("只能访问当前登录用户的数据");
        return user;
    }

    @PostMapping("/product-favorite")
    public ServerResponseEntity<Boolean> favorite(@RequestParam("productId") Long product,
            @RequestParam(value="userId", required=false) Long user) {
        return success(store.favorite(owner(user), product, true));
    }

    @DeleteMapping("/product-favorite")
    public ServerResponseEntity<Boolean> unfavorite(@RequestParam("productId") Long product,
            @RequestParam(value="userId", required=false) Long user) {
        return success(store.favorite(owner(user), product, false));
    }

    @GetMapping("/product-favorite/check")
    public ServerResponseEntity<Boolean> isFavorite(@RequestParam("productId") Long product,
            @RequestParam(value="userId", required=false) Long user) {
        return success(store.isFavorite(owner(user), product));
    }

    @PostMapping("/product-favorite/user/{userId}")
    public ServerResponseEntity<?> favorites(@PathVariable("userId") Long user,
            @RequestBody(required=false) PageParam<MallProductFavorite> page) {
        return success(store.favorites(owner(user), page));
    }

    @GetMapping("/product-review/check-reviewable")
    public ServerResponseEntity<Boolean> check(@RequestParam("orderId") Long order,
            @RequestParam("productId") Long product, @RequestParam(value="userId", required=false) Long user) {
        return success(store.canReview(owner(user), product, order));
    }

    @GetMapping("/product-review/user/{userId}/reviewable")
    public ServerResponseEntity<?> unreviewed(@PathVariable("userId") Long user) {
        return success(store.reviewable(owner(user)));
    }

    @PostMapping("/product-review")
    public ServerResponseEntity<Long> publish(@RequestBody MallProductReview review) {
        return success(store.publish(owner(review.getUserId()), review));
    }

    @GetMapping("/product-review/{id}")
    public ServerResponseEntity<?> review(@PathVariable("id") Long id) {
        return success(store.review(id, MallIdentity.userId()));
    }

    @PostMapping("/product-review/product/{id}")
    public ServerResponseEntity<?> reviews(@PathVariable("id") Long product,
            @RequestBody(required=false) PageParam<MallProductReview> page) {
        return success(store.reviews(product, page));
    }

    @PostMapping("/product-review/pending-audit")
    public ServerResponseEntity<?> pending(@RequestBody(required=false) PageParam<MallProductReview> page) {
        MallIdentity.staff("mall:review:manage");
        return success(store.pending(page));
    }

    @PutMapping("/product-review/{id}/audit")
    public ServerResponseEntity<Void> audit(@PathVariable("id") Long id, @RequestParam("status") int status,
            @RequestParam(value="auditRemark",required=false) String remark) {
        store.audit(id, status, remark, MallIdentity.staff("mall:review:manage"));
        return success();
    }

    @PostMapping("/product-review/{id}/like")
    public ServerResponseEntity<Integer> like(@PathVariable("id") Long id,
            @RequestParam(value="userId", required=false) Long user) {
        return success(store.like(owner(user), id, true));
    }

    @DeleteMapping("/product-review/{id}/like")
    public ServerResponseEntity<Integer> unlike(@PathVariable("id") Long id,
            @RequestParam(value="userId", required=false) Long user) {
        return success(store.like(owner(user), id, false));
    }
}
