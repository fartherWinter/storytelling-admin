package com.chennian.storytelling.service.inventory;

import com.chennian.storytelling.common.exception.ServiceException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.*;

@Service
@Transactional(readOnly = true)
public class Scenarios {
    private final InventoryLedger ledger;
    private final JdbcTemplate db;
    private final ObjectMapper json;

    public Scenarios(InventoryLedger ledger, JdbcTemplate db, ObjectMapper json) {
        this.ledger = ledger;
        this.db = db;
        this.json = json;
    }

    public record Input(long productId, long revision, Forecast.Assumptions assumptions) {}
    public record Branch(String id, Forecast.Result result) {}
    public record Comparison(String id, Input input, long latest, List<Branch> branches) {}
    public record Actual(LocalDate date, boolean partial, int source, int target, int sourceGap, int targetGap,
                         List<InventoryLedger.Leg> movements) {}

    @Transactional
    public Comparison create(long actor, Input input) {
        return save(actor, input, baseline(input), List.of());
    }

    InventoryLedger.Replay baseline(Input input) {
        var spec = input.assumptions();
        if (spec == null || db.queryForObject("SELECT COUNT(*) FROM erp_warehouse WHERE status=1 AND id IN (?,?)",
                Integer.class, spec.sourceId(), spec.targetId()) != 2) throw new ServiceException("请选择两个启用的仓库");
        return ledger.replay(input.productId(), input.revision());
    }

    // A planning run shares one verified replay across all its branches and stress variants.
    Comparison save(long actor, Input input, InventoryLedger.Replay replay, List<Integer> quantities) {
        var spec = input.assumptions();
        String id = UUID.randomUUID().toString();
        // V0 precedes the first receipt. Live scenarios always start today, even for slow-moving products.
        db.update("""
                INSERT INTO erp_simulation(id,owner_id,product_id,revision,assumptions,start_on)
                VALUES(?,?,?,?,?,IF(?,CURRENT_DATE,(SELECT DATE(occurred_at) FROM erp_inventory_event
                    WHERE product_id=? AND revision=?)))
                """, id, actor, input.productId(), input.revision(), encode(spec),
                replay.latest() == replay.revision(), input.productId(), Math.max(1, input.revision()));
        store(id, Forecast.run(replay.positions(), spec, 0));
        for (int quantity : quantities) store(id, Forecast.run(replay.positions(), spec, quantity));
        return compare(actor, id);
    }

    @Transactional
    public Comparison branch(long actor, String id, int quantity) {
        Input input = input(actor, id);
        if (db.queryForObject("SELECT run_key IS NOT NULL FROM erp_simulation WHERE id=?", Boolean.class, id)) {
            throw new ServiceException("已保存的补货方案不能追加分支，请重新推演");
        }
        var base = ledger.replay(input.productId(), input.revision());
        store(id, Forecast.run(base.positions(), input.assumptions(), quantity));
        return compare(actor, id);
    }

    private void store(String id, Forecast.Result result) {
        db.update("""
             INSERT INTO erp_simulation_branch(id,simulation_id,quantity,rule_version,result)
             VALUES(?,?,?,1,?) ON DUPLICATE KEY UPDATE id=id
             """, UUID.randomUUID().toString(), id, result.quantity(), encode(result));
    }

    public Comparison compare(long actor, String id) {
        Input input = input(actor, id);
        var branches = db.query("SELECT id,result FROM erp_simulation_branch WHERE simulation_id=?",
                (rs, n) -> new Branch(rs.getString(1), decode(rs.getString(2), Forecast.Result.class)), id);
        branches.sort(Comparator.comparingLong((Branch b) -> b.result().shortage()).thenComparingInt(b -> b.result().quantity()));
        return new Comparison(id, input, ledger.latest(input.productId()), branches);
    }

    public List<Map<String, Object>> history(long actor, long product) {
        return db.queryForList("""
            SELECT id,revision,created_at AS createdAt,run_name AS name,pressure_tag AS tag FROM erp_simulation
            WHERE owner_id=? AND product_id=? ORDER BY created_at DESC LIMIT 50
            """, actor, product);
    }

    public List<Actual> review(long actor, String id, String branchId) {
        var comparison = compare(actor, id);
        var result = comparison.branches.stream().filter(b -> b.id.equals(branchId)).findFirst()
                .orElseThrow(() -> new ServiceException("方案不属于此场景")).result;
        var input = comparison.input;
        var dates = db.queryForObject("SELECT start_on,CURRENT_DATE FROM erp_simulation WHERE id=?",
                (rs, n) -> List.of(rs.getDate(1).toLocalDate(), rs.getDate(2).toLocalDate()), id);
        var start = dates.getFirst();
        var today = dates.getLast();
        var stock = ledger.replay(input.productId, input.revision).positions();
        var legs = ledger.timeline(input.productId, null, start.atStartOfDay(), start.plusDays(7).atStartOfDay(), comparison.latest);
        long source = input.assumptions.sourceId(), target = input.assumptions.targetId();
        int a = stock.getOrDefault(source, Stock.EMPTY).quantity();
        int b = stock.getOrDefault(target, Stock.EMPTY).quantity();
        var actuals = new ArrayList<Actual>();
        for (var point : result.points()) {
            var date = start.plusDays(point.day() - 1);
            if (date.isAfter(today)) break;
            var daily = legs.stream().filter(l -> l.revision() > input.revision && l.at().toLocalDate().equals(date)
                    && (l.warehouseId() == source || l.warehouseId() == target)).toList();
            for (var leg : daily) {
                if (leg.warehouseId() == source) a = leg.after();
                else b = leg.after();
            }
            actuals.add(new Actual(date, date.equals(today), a, b, a - point.source(), b - point.target(), daily));
        }
        return actuals;
    }

    public String checkBranch(long actor, String branchId, long product, long revision, long source, long target, int quantity) {
        return db.query("""
            SELECT s.assumptions,s.run_key FROM erp_simulation s JOIN erp_simulation_branch b ON b.simulation_id=s.id
            WHERE b.id=? AND s.owner_id=? AND s.product_id=? AND s.revision=? AND b.quantity=?
              AND (s.pressure_tag IS NULL OR (s.pressure_tag='BASE' AND s.start_on=CURRENT_DATE))
            """, rs -> {
            if (!rs.next()) throw new ServiceException("推演分支与申请不匹配，请按最新库存重算");
            var spec = decode(rs.getString(1), Forecast.Assumptions.class);
            if (spec.sourceId() != source || spec.targetId() != target) throw new ServiceException("调拨仓库与推演分支不匹配");
            return rs.getString(2);
        }, branchId, actor, product, revision, quantity);
    }

    private Input input(long actor, String id) {
        return db.query("""
                SELECT product_id,revision,assumptions FROM erp_simulation WHERE id=? AND owner_id=?
                """, rs -> {
            if (!rs.next()) throw new ServiceException("推演场景不存在");
            return new Input(rs.getLong(1), rs.getLong(2), decode(rs.getString(3), Forecast.Assumptions.class));
        }, id, actor);
    }

    private String encode(Object value) {
        try { return json.writeValueAsString(value); }
        catch (JsonProcessingException e) { throw new IllegalStateException("无法保存推演", e); }
    }

    private <T> T decode(String value, Class<T> type) {
        try { return json.readValue(value, type); }
        catch (JsonProcessingException e) { throw new IllegalStateException("无法读取推演", e); }
    }
}
