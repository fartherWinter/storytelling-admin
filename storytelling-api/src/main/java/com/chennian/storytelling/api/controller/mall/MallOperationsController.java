package com.chennian.storytelling.api.controller.mall;

import com.chennian.storytelling.api.config.MallIdentity;
import com.chennian.storytelling.common.exception.ServiceException;
import com.chennian.storytelling.common.response.ServerResponseEntity;
import com.chennian.storytelling.service.mall.MallFulfillmentService;
import com.chennian.storytelling.service.mall.MallFulfillmentService.Action;
import com.chennian.storytelling.service.mall.MallFulfillmentService.Evidence;
import com.chennian.storytelling.service.mall.MallOperationsService;
import com.chennian.storytelling.service.mall.MallOperationsService.Filter;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.bind.annotation.*;

import static com.chennian.storytelling.common.response.ServerResponseEntity.success;

@RestController
@Profile("mall-core")
@RequestMapping("/mall/admin")
public class MallOperationsController {
    private final MallOperationsService operations;
    private final MallFulfillmentService fulfillment;

    public MallOperationsController(MallOperationsService operations, MallFulfillmentService fulfillment) {
        this.operations = operations;
        this.fulfillment = fulfillment;
    }

    @ModelAttribute
    public void staffOnly() { MallIdentity.staff("mall:operations:view"); }

    @ExceptionHandler(ServiceException.class)
    public ServerResponseEntity<Void> invalid(ServiceException error) {
        return ServerResponseEntity.showFailMsg(error.getMessage());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ServerResponseEntity<Void> duplicate() {
        return ServerResponseEntity.showFailMsg("存在重复的编码、运单、退款凭证或无效数据");
    }

    @GetMapping("/summary")
    public ServerResponseEntity<?> summary() { return success(operations.summary()); }

    @GetMapping("/analytics")
    public ServerResponseEntity<?> analytics(@RequestParam(defaultValue = "30") int days) {
        return success(operations.analytics(days));
    }

    @GetMapping("/categories")
    public ServerResponseEntity<?> categories() { return success(operations.categories()); }

    @PostMapping({"/categories", "/categories/{id}"})
    public ServerResponseEntity<?> saveCategory(@PathVariable(required=false) Long id,
                                                @RequestBody MallOperationsService.Category input) {
        MallIdentity.staff("mall:catalog:edit");
        operations.saveCategory(id,input);
        return success();
    }

    @PutMapping("/products/{id}")
    public ServerResponseEntity<?> saveProduct(@PathVariable long id, @RequestBody MallOperationsService.Product input) {
        MallIdentity.staff("mall:catalog:edit");
        operations.saveProduct(id,input);
        return success();
    }

    @GetMapping("/products/{id}/skus")
    public ServerResponseEntity<?> skus(@PathVariable long id) { return success(operations.skus(id)); }

    @GetMapping("/{area:products|orders|returns|reviews|reconcile}")
    public ServerResponseEntity<?> list(@PathVariable String area, @RequestParam(required=false) String keyword,
            @RequestParam(required=false) String status, @RequestParam(defaultValue="1") int current,
            @RequestParam(defaultValue="20") int size, @RequestParam(required=false) Long categoryId,
            @RequestParam(defaultValue="false") boolean negative) {
        Filter filter = new Filter(keyword,status,current,size,categoryId,negative);
        return success(switch (area) {
            case "products" -> operations.products(filter);
            case "orders" -> operations.orders(filter);
            case "returns" -> operations.returns(filter);
            case "reviews" -> operations.reviews(filter);
            case "reconcile" -> operations.reconciliation(filter);
            default -> throw new ServiceException("无效的业务类型");
        });
    }

    @GetMapping("/orders/{id}")
    public ServerResponseEntity<?> detail(@PathVariable long id) { return success(operations.detail(id)); }

    @PostMapping("/orders/{id}/ship")
    public ServerResponseEntity<?> ship(@PathVariable long id, @RequestBody Evidence evidence) {
        fulfillment.ship(id, evidence, MallIdentity.staff("mall:order:ship"));
        return success();
    }

    @PostMapping("/orders/{id}/returns")
    public ServerResponseEntity<?> open(@PathVariable long id, @RequestBody MallFulfillmentService.Request input) {
        return success(fulfillment.open(id, input, MallIdentity.staff("mall:aftercare:manage")));
    }

    @PostMapping("/returns/{id}/{action}")
    public ServerResponseEntity<?> advance(@PathVariable long id, @PathVariable Action action, @RequestBody Evidence data) {
        fulfillment.advance(id, action, data, MallIdentity.staff("mall:aftercare:manage"));
        return success();
    }

    public record Reply(String content) {}
    @PostMapping("/reviews/{id}/reply")
    public ServerResponseEntity<?> reply(@PathVariable long id, @RequestBody Reply reply) {
        MallIdentity.staff("mall:review:manage");
        operations.reply(id, reply.content());
        return success();
    }
}
