package com.chennian.storytelling.service.mall;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.chennian.storytelling.bean.model.mall.MallCategory;
import com.chennian.storytelling.bean.model.mall.MallProduct;
import com.chennian.storytelling.bean.model.mall.MallProductFavorite;
import com.chennian.storytelling.bean.model.mall.MallProductReview;
import com.chennian.storytelling.bean.model.mall.MallProductSku;
import com.chennian.storytelling.common.exception.ServiceException;
import com.chennian.storytelling.common.utils.PageParam;
import com.fasterxml.jackson.annotation.JsonAlias;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.BeanPropertyRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Local storefront: the same catalog, ownership and review ledger serve all requests. */
@Service
@Profile("mall-core")
public class MallCoreService {
    private final JdbcTemplate db;

    public MallCoreService(JdbcTemplate db) { this.db = db; }

    public record Purchase(String orderNo, long skuId, int quantity) {}
    public record Receipt(long id, String orderNo, int status, BigDecimal amount, long skuId, int quantity) {}
    public enum Step {
        CANCEL(0,4), PAY(0,1), SHIP(1,2), RECEIVE(2,3);
        final int from;
        final int to;
        Step(int from, int to) { this.from = from; this.to = to; }
    }

    private static final String RECEIPT = """
        SELECT o.id,o.order_sn,o.status,o.total_amount,s.product_sku_id,s.product_quantity FROM mall_order o
        JOIN mall_sub_order s ON s.order_id=o.id
        """;

    private Receipt receipt(java.sql.ResultSet rs, int index) throws java.sql.SQLException {
        return new Receipt(rs.getLong(1),rs.getString(2),rs.getInt(3),rs.getBigDecimal(4),rs.getLong(5),rs.getInt(6));
    }

    public List<Receipt> orders(long owner) {
        return db.query(RECEIPT + " WHERE o.user_id=? ORDER BY o.id DESC LIMIT 100", this::receipt, owner);
    }

    @Transactional
    public Receipt place(long buyer, Purchase order) {
        require(order.orderNo != null && order.orderNo.matches("[A-Za-z0-9._:-]{1,80}") && order.quantity>0,
                "请核对订单号和数量");
        var sku = lockSku(order.skuId);
        var existing = db.query(RECEIPT + " WHERE o.order_sn=? AND o.user_id=? FOR UPDATE", this::receipt, order.orderNo, buyer);
        if (!existing.isEmpty()) {
            var row = existing.getFirst();
            require(row.skuId == order.skuId && row.quantity == order.quantity && row.orderNo.equals(order.orderNo), "订单号已用于其他请求");
            return row;
        }
        var product = product(sku.getProductId());
        require(sku.getStatus()==1 && sku.getStock()>=order.quantity,"SKU 已停用或库存不足");
        var amount = sku.getSalePrice().multiply(BigDecimal.valueOf(order.quantity));
        db.update("INSERT INTO mall_order(order_sn,user_id,status,total_amount) VALUES (?,?,0,?)",order.orderNo,buyer,amount);
        Long id = insertedId();
        db.update("""
            INSERT INTO mall_sub_order(order_id,order_sn,product_id,product_sku_id,product_name,product_price,product_quantity,total_amount)
            VALUES(?,?,?,?,?,?,?,?)
            """, id,order.orderNo,sku.getProductId(),order.skuId,product.getProductName(),sku.getSalePrice(),order.quantity,amount);
        db.update("UPDATE mall_product_sku SET stock=stock-? WHERE id=?", order.quantity,order.skuId);
        refreshProduct(sku.getProductId(), null);
        return new Receipt(id, order.orderNo, 0, amount, order.skuId, order.quantity);
    }

    @Transactional
    public Receipt transition(long id, Long buyer, Step step) {
        var entries = db.query(RECEIPT+" WHERE o.id=? FOR UPDATE",this::receipt,id);
        require(entries.size()==1 && (step==Step.SHIP || db.queryForObject("SELECT user_id FROM mall_order WHERE id=?",
                Long.class,id).equals(buyer)), "订单不存在");
        var order = entries.getFirst();
        if (order.status==step.to) return order;
        require(order.status==step.from, "当前订单状态不支持此操作");
        if (step==Step.SHIP) {
            require(db.queryForList("SELECT id FROM mall_aftercare WHERE reserved_order_id=? FOR UPDATE", Long.class, id).isEmpty(),
                    "订单正在售后或已退款，无法发货");
        }
        if (step==Step.CANCEL) {
            var sku = lockSku(order.skuId);
            db.update("UPDATE mall_product_sku SET stock=stock+? WHERE id=?", order.quantity, order.skuId);
            refreshProduct(sku.getProductId(),null);
        }
        String extra = switch (step) {
            case PAY -> ",payment_time=NOW(),pay_amount=total_amount";
            case SHIP -> ",delivery_time=NOW()";
            case RECEIVE -> ",receive_time=NOW()";
            case CANCEL -> "";
        };
        db.update("UPDATE mall_order SET status=?"+extra+" WHERE id=?",step.to,id);
        return new Receipt(id,order.orderNo,step.to,order.amount,order.skuId,order.quantity);
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new ServiceException(message);
    }

    private static void price(BigDecimal value) {
        require(value != null && value.signum() >= 0 && value.stripTrailingZeros().scale() <= 2,
                "价格必须为非负数，最多两位小数");
    }

    private Long insertedId() {
        return db.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
    }

    private <T> T one(String sql, Class<T> type, Object... args) {
        List<T> rows = db.query(sql, BeanPropertyRowMapper.newInstance(type), args);
        require(!rows.isEmpty(), "记录不存在或不可见");
        return rows.get(0);
    }

    private <T> Page<T> page(PageParam<T> requested, Class<T> type, String query, Object... args) {
        long size = requested == null ? 10 : Math.min(100, Math.max(1, requested.getSize()));
        long current = requested == null ? 1 : Math.min(Integer.MAX_VALUE, Math.max(1, requested.getCurrent()));
        Long count = db.queryForObject("SELECT COUNT(*) FROM (" + query + ") as matched", Long.class, args);
        Page<T> result = new Page<>(current, size, count);
        List<Object> values = new ArrayList<>(List.of(args));
        values.add(size);
        values.add((current - 1) * size);
        result.setRecords(db.query(query + " ORDER BY id DESC LIMIT ? OFFSET ?", BeanPropertyRowMapper.newInstance(type), values.toArray()));
        return result;
    }

    public List<MallCategory> categories() {
        return db.query("SELECT id, category_code, category_name, parent_id FROM mall_category WHERE status=1 AND is_show=1 ORDER BY sort,id",
                BeanPropertyRowMapper.newInstance(MallCategory.class));
    }

    private static final String CATALOG = """
            SELECT p.id AS id,p.product_code,p.product_name,p.category_id,c.category_name,p.main_image,
                   p.description,p.sale_price,p.stock,p.status,p.unit
            FROM mall_product p JOIN mall_category c ON c.id=p.category_id
            WHERE p.status=1 AND c.status=1 AND c.is_show=1
            """;

    public MallProduct product(Long id) {
        return one(CATALOG + " AND p.id=?", MallProduct.class, id);
    }

    public Page<MallProduct> products(PageParam<MallProduct> page, String keyword, Long category) {
        String term = "%" + (keyword == null ? "" : keyword.trim()) + "%";
        return page(page, MallProduct.class, CATALOG + " AND (p.product_name LIKE ? OR p.product_code LIKE ?) AND (?=0 OR p.category_id=?)",
                term, term, category == null ? 0 : category, category == null ? 0 : category);
    }

    @Transactional
    public Long addProduct(MallProduct input) {
        require(StringUtils.hasText(input.getProductCode()) && StringUtils.hasText(input.getProductName()), "商品名称和编码不能为空");
        price(input.getSalePrice());
        int rows = db.update("""
                INSERT INTO mall_product(product_code,product_name,category_id,category_name,sale_price,unit,description)
                SELECT ?,?,id,category_name,?,?,? FROM mall_category WHERE id=? AND status=1
                """, input.getProductCode(), input.getProductName(), input.getSalePrice(), input.getUnit(), input.getDescription(), input.getCategoryId());
        require(rows == 1, "无效的商品分类");
        return insertedId();
    }

    private static final String SKUS = "SELECT id,product_id,sku_name,sku_code,sku_attributes,sale_price,market_price,stock,status,is_default FROM mall_product_sku";

    public List<MallProductSku> skus(Long productId) {
        product(productId);
        return db.query(SKUS + " WHERE product_id=? AND status=1 ORDER BY is_default DESC,id",
                BeanPropertyRowMapper.newInstance(MallProductSku.class), productId);
    }

    public MallProductSku sku(Long id) {
        return one(SKUS + " WHERE id=?", MallProductSku.class, id);
    }

    // Lock the parent before touching any SKU, including creation and default replacement.
    private void lockProduct(Long productId) {
        require(productId != null && !db.queryForList("SELECT id FROM mall_product WHERE id=? FOR UPDATE", Long.class, productId).isEmpty(), "商品不存在");
    }

    private MallProductSku lockSku(Long skuId) {
        List<Long> parents = db.queryForList("SELECT product_id FROM mall_product_sku WHERE id=?", Long.class, skuId);
        require(!parents.isEmpty(), "SKU 不存在");
        lockProduct(parents.get(0));
        return one("SELECT * FROM mall_product_sku WHERE id=? FOR UPDATE", MallProductSku.class, skuId);
    }

    private void refreshProduct(Long productId, Long preferred) {
        List<MallProductSku> enabled = db.query(SKUS + " WHERE product_id=? AND status=1 ORDER BY is_default DESC,id FOR UPDATE",
                BeanPropertyRowMapper.newInstance(MallProductSku.class), productId);
        if (enabled.isEmpty()) {
            db.update("UPDATE mall_product SET stock=0 WHERE id=?", productId);
            return;
        }
        MallProductSku selected = preferred == null ? enabled.get(0) : enabled.stream()
                .filter(row -> row.getId().equals(preferred)).findFirst().orElseThrow(() -> new ServiceException("默认 SKU 必须启用且属于本商品"));
        if (selected.getIsDefault() != 1) {
            db.update("UPDATE mall_product_sku SET is_default=0 WHERE product_id=? AND is_default=1", productId);
            require(db.update("UPDATE mall_product_sku SET is_default=1 WHERE id=? AND status=1", selected.getId()) == 1, "设置默认 SKU 失败");
        }
        long total = enabled.stream().mapToLong(MallProductSku::getStock).sum();
        require(total <= Integer.MAX_VALUE, "商品总库存超出范围");
        db.update("UPDATE mall_product SET stock=?,sale_price=? WHERE id=?", total, selected.getSalePrice(), productId);
    }

    @Transactional
    public Long addSku(MallProductSku input) {
        require(input != null && StringUtils.hasText(input.getSkuCode()) && StringUtils.hasText(input.getSkuName()), "请填写 SKU 名称和编码");
        price(input.getSalePrice());
        if (input.getMarketPrice() != null) price(input.getMarketPrice());
        if (input.getCostPrice() != null) price(input.getCostPrice());
        int status = input.getStatus() == null ? 1 : input.getStatus();
        int stock = input.getStock() == null ? 0 : input.getStock();
        boolean preferred = Integer.valueOf(1).equals(input.getIsDefault());
        require(stock >= 0 && (status == 1 || status == 0 && !preferred), "SKU 数量或状态不合法");
        lockProduct(input.getProductId());
        db.update("""
                INSERT INTO mall_product_sku(product_id,sku_name,sku_code,sku_attributes,market_price,sale_price,cost_price,stock,status)
                VALUES(?,?,?,?,?,?,?,?,?)
                """, input.getProductId(), input.getSkuName(), input.getSkuCode(), input.getSkuAttributes(),
                input.getMarketPrice(), input.getSalePrice(), input.getCostPrice(), stock, status);
        Long id = insertedId();
        refreshProduct(input.getProductId(), preferred ? id : null);
        return id;
    }

    @Transactional
    public List<Long> addSkus(List<MallProductSku> rows) {
        checkBatch(rows);
        return rows.stream().map(this::addSku).toList();
    }

    @Transactional
    public void updateSku(Long id, MallProductSku row) {
        MallProductSku current = lockSku(id);
        require(row.getProductId() == null || row.getProductId().equals(current.getProductId()), "不能更换所属商品");
        require(row.getSkuCode() == null || StringUtils.hasText(row.getSkuCode()), "SKU 编码不能为空");
        require(row.getSkuName() == null || StringUtils.hasText(row.getSkuName()), "SKU 名称不能为空");
        require(row.getSkuCode() != null || row.getSkuName() != null || row.getSkuAttributes() != null, "请提供要更新的 SKU 信息");
        db.update("UPDATE mall_product_sku SET sku_code=COALESCE(?,sku_code),sku_name=COALESCE(?,sku_name),sku_attributes=COALESCE(?,sku_attributes) WHERE id=?",
                row.getSkuCode(),row.getSkuName(),row.getSkuAttributes(),id);
    }

    @Transactional
    public void setDefault(Long id) {
        MallProductSku row = lockSku(id);
        require(row.getStatus() == 1, "停用的 SKU 不能设为默认");
        refreshProduct(row.getProductId(), id);
    }

    @Transactional
    public void setStatus(List<Long> ids, int status) {
        checkBatch(ids);
        require(status == 0 || status == 1, "SKU 状态不正确");
        for (Long id : ids) {
            MallProductSku row = lockSku(id);
            db.update("UPDATE mall_product_sku SET status=?,is_default=IF(?=0,0,is_default) WHERE id=?", status, status, id);
            refreshProduct(row.getProductId(), null);
        }
    }

    public record StockChange(Long skuId, @JsonAlias("stock") Integer stockQuantity, String operationType) {}
    public record PriceChange(Long skuId, BigDecimal marketPrice, BigDecimal salePrice, BigDecimal costPrice) {}

    private static void checkBatch(List<?> rows) {
        require(rows != null && !rows.isEmpty() && rows.size() <= 100 && rows.stream().noneMatch(java.util.Objects::isNull), "批次需包含 1 到 100 行有效数据");
    }

    @Transactional
    public void changeStock(List<StockChange> rows) {
        checkBatch(rows);
        for (StockChange change : rows) {
            require(change.stockQuantity() != null && change.stockQuantity() >= 0, "SKU 数量不能为空或负数");
            MallProductSku row = lockSku(change.skuId());
            long quantity = change.stockQuantity();
            String operation = change.operationType() == null ? "set" : change.operationType().toLowerCase(Locale.ROOT);
            long next = switch (operation) {
                case "in", "increase", "add" -> row.getStock() + quantity;
                case "out", "decrease", "subtract" -> row.getStock() - quantity;
                case "set", "adjust" -> quantity;
                default -> throw new ServiceException("不支持的库存操作");
            };
            require(next >= 0 && next <= Integer.MAX_VALUE, "SKU 库存不足或超出范围");
            db.update("UPDATE mall_product_sku SET stock=? WHERE id=?", next, row.getId());
            refreshProduct(row.getProductId(), null);
        }
    }

    @Transactional
    public void changePrice(List<PriceChange> rows) {
        checkBatch(rows);
        for (PriceChange change : rows) {
            require(change.marketPrice() != null || change.salePrice() != null || change.costPrice() != null, "请提供价格");
            if (change.marketPrice() != null) price(change.marketPrice());
            if (change.salePrice() != null) price(change.salePrice());
            if (change.costPrice() != null) price(change.costPrice());
            MallProductSku row = lockSku(change.skuId());
            db.update("UPDATE mall_product_sku SET market_price=COALESCE(?,market_price),sale_price=COALESCE(?,sale_price),cost_price=COALESCE(?,cost_price) WHERE id=?",
                    change.marketPrice(), change.salePrice(), change.costPrice(), row.getId());
            refreshProduct(row.getProductId(), null);
        }
    }

    @Transactional
    public boolean favorite(Long user, Long product, boolean add) {
        if (add) {
            product(product);
            db.update("""
                    INSERT INTO mall_product_favorite (user_id,product_id,product_name,product_image,product_price)
                    SELECT ?,p.id,p.product_name,p.main_image,p.sale_price FROM mall_product p WHERE p.id=?
                    ON DUPLICATE KEY UPDATE user_id=?
                    """, user, product, user);
        } else {
            db.update("DELETE FROM mall_product_favorite WHERE user_id=? AND product_id=?", user, product);
        }
        return isFavorite(user, product);
    }

    public boolean isFavorite(Long user, Long product) {
        return Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 FROM mall_product_favorite WHERE user_id=? AND product_id=?)",
                Boolean.class, user, product));
    }

    public Page<MallProductFavorite> favorites(Long user, PageParam<MallProductFavorite> page) {
        return page(page, MallProductFavorite.class, "SELECT * FROM mall_product_favorite WHERE user_id=?", user);
    }

    private static final String PURCHASES = """
            FROM mall_order o JOIN mall_sub_order s ON o.id=s.order_id
            WHERE o.user_id=? AND o.status=3
              AND NOT EXISTS (SELECT 1 FROM mall_product_review r
                              WHERE r.user_id=o.user_id AND r.order_id=o.id AND r.product_id=s.product_id)
            """;

    public List<Map<String, Object>> reviewable(Long user) {
        return db.queryForList("SELECT DISTINCT o.id AS orderId,s.product_id AS productId,s.product_name AS productName " +
                PURCHASES + " ORDER BY orderId DESC", user);
    }

    public boolean canReview(Long user, Long product, Long order) {
        return Boolean.TRUE.equals(db.queryForObject("SELECT EXISTS(SELECT 1 " + PURCHASES +
                " AND s.product_id=? AND o.id=?)", Boolean.class, user, product, order));
    }

    @Transactional
    public Long publish(Long user, MallProductReview input) {
        require(input.getRating() != null && input.getRating().compareTo(BigDecimal.ONE) >= 0
                && input.getRating().compareTo(BigDecimal.valueOf(5)) <= 0, "评分需在 1 到 5 之间");
        require(StringUtils.hasText(input.getContent()) && input.getContent().length() <= 2000, "请填写 1 至 2000 字的评价");
        List<Long> lines = db.queryForList("SELECT s.id " + PURCHASES +
                " AND o.id=? AND s.product_id=? AND (? IS NULL OR s.product_sku_id=?) FOR UPDATE",
                Long.class, user, input.getOrderId(), input.getProductId(), input.getSkuId(), input.getSkuId());
        require(!lines.isEmpty(), "订单不属于当前用户、未完成、商品不匹配或已评价");
        int rows = db.update("""
                INSERT INTO mall_product_review (user_id,product_id,order_id,sku_id,user_nickname,content,rating,status)
                SELECT id,?,?,?,nickname,?,?,0 FROM mall_user WHERE id=? AND status=1
                """, input.getProductId(), input.getOrderId(), input.getSkuId(),
                input.getContent().strip(), input.getRating(), user);
        require(rows == 1, "用户不可用");
        return insertedId();
    }

    public MallProductReview review(Long reviewId, Long user) {
        return one("SELECT id,product_id,user_id,user_nickname,content,rating,status,like_count,create_time,merchant_reply,merchant_reply_time FROM mall_product_review WHERE id=? AND (status=1 OR user_id=?)",
                MallProductReview.class, reviewId, user);
    }

    public Page<MallProductReview> reviews(Long productId, PageParam<MallProductReview> page) {
        return page(page, MallProductReview.class,
                "SELECT id,product_id,user_nickname,content,rating,status,like_count,create_time,merchant_reply,merchant_reply_time FROM mall_product_review WHERE product_id=? AND status=1", productId);
    }

    public Page<MallProductReview> pending(PageParam<MallProductReview> page) {
        return page(page, MallProductReview.class, "SELECT * FROM mall_product_review WHERE status=0");
    }

    @Transactional
    public void audit(Long reviewId, int status, String remark, long actor) {
        require(status == 1 || status == 2, "只能选择通过或驳回");
        require(status == 1 || StringUtils.hasText(remark), "请填写驳回原因");
        require(db.update("UPDATE mall_product_review SET status=?,audit_remark=?,audit_time=NOW(),audit_by=? WHERE id=? AND status=0",
                status, remark, actor, reviewId) == 1, "评价不存在或已审核");
    }

    @Transactional
    public int like(Long user, Long reviewId, boolean add) {
        // Serialize mutations per review. Both the relation and its materialized count commit together.
        List<Long> visible = db.queryForList("SELECT id FROM mall_product_review WHERE id=? AND status=1 FOR UPDATE",
                Long.class, reviewId);
        require(!visible.isEmpty(), "只有已通过审核的评价可以点赞");
        if (add) {
            db.update("INSERT INTO mall_product_review_like (review_id,user_id) VALUES (?,?) ON DUPLICATE KEY UPDATE user_id=?",
                    reviewId, user, user);
        } else {
            db.update("DELETE FROM mall_product_review_like WHERE review_id=? AND user_id=?", reviewId, user);
        }
        int count = db.queryForObject("SELECT COUNT(*) FROM mall_product_review_like WHERE review_id=?", Integer.class, reviewId);
        db.update("UPDATE mall_product_review SET like_count=? WHERE id=?", count, reviewId);
        return count;
    }
}
