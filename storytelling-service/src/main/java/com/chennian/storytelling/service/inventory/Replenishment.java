package com.chennian.storytelling.service.inventory;

import com.chennian.storytelling.common.exception.ServiceException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/** A batch is a group of independent, immutable product decisions, never a stock posting. */
@Service
@Transactional(readOnly=true)
@RequiredArgsConstructor
public class Replenishment {
    private final Scenarios scenarios;
    private final DemandCatalogue catalogue;
    private final JdbcTemplate db;
    private final ObjectMapper json;

    public enum Mode { SINGLE, PRESSURE, BATCH }
    public record Origin(String kind, String skuCode, Long mappingId, LocalDate cutoff, List<Integer> original) {}
    public record Run(UUID runKey, String name, Mode mode, Scenarios.Input input, List<Integer> amounts,
                      BigDecimal unitFee, Origin origin, List<Forecast.Day> schedule) {
        // MySQL JSON can drop trailing zeroes. Treat 1.20 and 1.2 as the same retry.
        public Run {
            if (unitFee != null) unitFee = unitFee.stripTrailingZeros();
        }
    }
    public record Detail(Run run, Scenarios.Comparison baseline, List<Scenarios.Comparison> stress,
                         String productCode, String productName, int sourceAvailable, int targetAvailable,
                         String planId, String adoptedBranch) {}
    public record Evidence(String scenarioId, String name, String source, long noTransfer, long selected,
                           Long delayed, Long growth, BigDecimal fee) {}

    public List<Forecast.Day> schedule(long product, long source, long target) {
        int[][] data = new int[7][4];
        db.query("""
            SELECT DATEDIFF(o.delivery_on,CURRENT_DATE),l.warehouse_id,o.kind,SUM(l.quantity-l.fulfilled-COALESCE((SELECT SUM(r.remaining) FROM erp_stock_reservation r WHERE r.line_id=l.id),0))
            FROM erp_trade_order o JOIN erp_trade_line l ON l.order_id=o.id AND l.revision=o.revision
            WHERE o.state IN ('APPROVED','PARTIAL') AND l.fulfilled<l.quantity AND l.product_id=?
              AND l.warehouse_id IN (?,?) AND o.delivery_on>=CURRENT_DATE
              AND o.delivery_on<DATE_ADD(CURRENT_DATE, INTERVAL 7 DAY)
            GROUP BY o.delivery_on,l.warehouse_id,o.kind
            """, rs -> {
            int field = (rs.getLong(2)==source ? 0 : 1) + ("SALE".equals(rs.getString(3)) ? 2 : 0);
            data[rs.getInt(1)][field] = Math.toIntExact(rs.getLong(4));
        }, product, source, target);
        return Arrays.stream(data).map(d -> new Forecast.Day(d[0], d[1], d[2], d[3])).toList();
    }

    @Transactional
    public Detail run(long actor, Run run) {
        if (run.runKey==null || run.mode==null || run.input==null || run.input.assumptions()==null
                || run.name==null || run.name.isBlank() || run.name.length()>80
                || run.unitFee!=null && (run.unitFee.signum()<0 || run.unitFee.scale()>2 || run.unitFee.precision()-run.unitFee.scale()>10)
                || run.amounts==null || run.amounts.size()>8 || run.amounts.stream().anyMatch(q -> q==null || q<=0)
                || run.amounts.size()!=new HashSet<>(run.amounts).size()) {
            throw new ServiceException("请核对方案名、单位费用与候选调拨量");
        }
        long product = run.input.productId();
        String key = run.runKey.toString();
        var existing = db.queryForList("SELECT id FROM erp_simulation WHERE owner_id=? AND run_key=? AND product_id=? LIMIT 1",
                String.class, actor, key, product);
        if (!existing.isEmpty()) {
            var previous = detail(actor, existing.getFirst());
            if (!previous.run.equals(run)) throw new ServiceException("本批次已保存此商品的其他条件，请新建批次");
            return previous;
        }
        var spec = run.input.assumptions();
        var basis = scenarios.baseline(run.input);
        if (run.mode==Mode.BATCH && basis.revision()!=basis.latest()) throw new ServiceException("库存已变化，请更新此行");
        if (run.schedule!=null && !schedule(product,spec.sourceId(),spec.targetId()).equals(run.schedule)) {
            throw new ServiceException("已审收发计划发生变化，请更新并确认合并");
        }
        validateOrigin(run);
        var saved = save(actor,run,basis,run.mode==Mode.PRESSURE ? "NORMAL" : "BASE",spec);
        if (run.mode!=Mode.SINGLE) {
            save(actor,run,basis,"DELAY",stress(spec,true));
            save(actor,run,basis,"GROWTH",stress(spec,false));
        }
        return detail(actor,saved.id());
    }

    private void validateOrigin(Run run) {
        var src = run.origin;
        if (src==null) return;
        if (!List.of("ONLINE","FILE","SAMPLE").contains(Objects.toString(src.kind,""))
                || src.skuCode==null || src.skuCode.isBlank() || src.skuCode.length()>100 || src.cutoff==null
                || src.original==null || src.original.size()!=7 || src.original.stream().anyMatch(v -> v==null || v<0)) {
            throw new ServiceException("请核对订单需求来源");
        }
        if ("ONLINE".equals(src.kind)) {
            if (src.mappingId==null) throw new ServiceException("请重新选择需求映射");
            var snapshot = catalogue.snapshot(src.mappingId,run.input.productId(),run.input.assumptions().targetId());
            if (!snapshot.skuCode().equals(src.skuCode) || !snapshot.cutoff().equals(src.cutoff)
                    || !Arrays.stream(snapshot.sales(),49,56).boxed().toList().equals(src.original)) {
                throw new ServiceException("实付记录已更新，请重新核对线上需求");
            }
        }
    }

    static Forecast.Assumptions stress(Forecast.Assumptions spec, boolean delay) {
        var days = new ArrayList<Forecast.Day>();
        for (int i=0; i<7; i++) {
            var d=spec.days().get(i);
            int arrival = delay ? (i<2 ? 0 : spec.days().get(i-2).targetIn()) : d.targetIn();
            long demand = delay ? d.targetDemand() : (d.targetDemand()*6L+4)/5;
            if (demand>Integer.MAX_VALUE) throw new ServiceException("增长后需求超出件数范围");
            days.add(new Forecast.Day(d.sourceIn(),arrival,d.sourceDemand(),(int)demand));
        }
        return new Forecast.Assumptions(spec.sourceId(),spec.targetId(),days);
    }

    private Scenarios.Comparison save(long actor, Run run, InventoryLedger.Replay basis, String tag, Forecast.Assumptions spec) {
        var item = scenarios.save(actor,new Scenarios.Input(basis.productId(),basis.revision(),spec),basis,run.amounts);
        int a = basis.positions().getOrDefault(spec.sourceId(),Stock.EMPTY).available();
        int b = basis.positions().getOrDefault(spec.targetId(),Stock.EMPTY).available();
        try {
            db.update("""
                UPDATE erp_simulation SET run_key=?,run_name=?,pressure_tag=?,unit_fee=?,
                  provenance=JSON_OBJECT('run',CAST(? AS JSON),'source',?,'target',?) WHERE id=?
                """,run.runKey.toString(),run.name,tag,run.unitFee,json.writeValueAsString(run),a,b,item.id());
        } catch (JsonProcessingException e) { throw new IllegalStateException("补货输入无法保存",e); }
        return item;
    }

    public Detail detail(long actor, String id) {
        return db.query("""
            SELECT s.run_key,s.product_id,s.provenance->'$.run',s.provenance->>'$.source',s.provenance->>'$.target',
                   p.product_code,p.product_name,t.id,t.branch_id
            FROM erp_simulation s JOIN erp_product p ON p.product_id=s.product_id
            LEFT JOIN erp_transfer_plan t ON t.owner_id=s.owner_id AND t.run_key=s.run_key AND t.product_id=s.product_id
            WHERE s.owner_id=? AND s.id=?
            """, rs -> {
            if (!rs.next()) throw new ServiceException("未找到本人的补货方案");
            var baseline = scenarios.compare(actor,id);
            if (rs.getString(1)==null) {
                return new Detail(null,baseline,List.of(),rs.getString(6),rs.getString(7),0,0,null,null);
            }
            var tags = db.query("""
                SELECT id,pressure_tag FROM erp_simulation WHERE owner_id=? AND run_key=? AND product_id=?
                ORDER BY FIELD(pressure_tag,'BASE','NORMAL','DELAY','GROWTH')
                """,(r,n)->r.getString(1),actor,rs.getString(1),rs.getLong(2));
            var variants = tags.stream().map(key->key.equals(id) ? baseline : scenarios.compare(actor,key)).toList();
            try {
                var run = json.readValue(rs.getString(3),Run.class);
                return new Detail(run,variants.getFirst(),variants.size()==3 ? variants : List.of(),
                        rs.getString(6),rs.getString(7),rs.getInt(4),rs.getInt(5),rs.getString(8),rs.getString(9));
            } catch (JsonProcessingException e) { throw new IllegalStateException("补货记录无法读取",e); }
        },actor,id);
    }

    public List<Map<String,Object>> batches(long actor) {
        return db.queryForList("""
            SELECT run_key AS runKey,MIN(run_name) AS name,COUNT(*) AS products,MAX(created_at) AS createdAt
            FROM erp_simulation WHERE owner_id=? AND pressure_tag='BASE' AND provenance->>'$.run.mode'='BATCH'
            GROUP BY run_key ORDER BY createdAt DESC LIMIT 50
            """,actor);
    }

    public List<Detail> batch(long actor,String key) {
        return db.queryForList("""
            SELECT id FROM erp_simulation WHERE owner_id=? AND run_key=? AND pressure_tag='BASE'
            AND provenance->>'$.run.mode'='BATCH' ORDER BY created_at,product_id
            """,String.class,actor,key).stream().map(id -> detail(actor,id)).toList();
    }

    public Evidence evidence(long actor,String branch) {
        var ids = db.queryForList("""
            SELECT s.id FROM erp_simulation_branch b JOIN erp_simulation s ON s.id=b.simulation_id
            WHERE b.id=? AND s.owner_id=? AND s.pressure_tag='BASE'
            """,String.class,branch,actor);
        if (ids.isEmpty()) return null;
        var item = detail(actor,ids.getFirst());
        int q = item.baseline.branches().stream().filter(b->branch.equals(b.id())).findFirst().orElseThrow().result().quantity();
        var run = item.run;
        String source = run.origin==null ? "手填" : switch (run.origin.kind) {
            case "ONLINE" -> "商城实付 · " + run.origin.skuCode;
            case "SAMPLE" -> "演示样例";
            default -> "文件导入";
        };
        if (run.schedule!=null) source += " + 已审收发";
        return new Evidence(item.baseline.id(),run.name,source,shortage(item.baseline,0),shortage(item.baseline,q),
                item.stress.isEmpty()?null:shortage(item.stress.get(1),q),
                item.stress.isEmpty()?null:shortage(item.stress.get(2),q),
                run.unitFee==null ? null : run.unitFee.multiply(BigDecimal.valueOf(q)));
    }

    private static long shortage(Scenarios.Comparison comparison,int quantity) {
        return comparison.branches().stream().filter(b->b.result().quantity()==quantity).findFirst().orElseThrow().result().shortage();
    }
}
