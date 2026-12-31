package com.chennian.storytelling.admin.operations;

import java.time.LocalDate;
import java.util.*;

/** Current plans and newly frozen scenarios share the same outstanding supply and demand. */
public final class MaterialAvailability {
    private MaterialAvailability() {}
    public static final String ACTIVE_JOBS="('PLAN','READY','RUNNING')";
    public static final String OPEN_ORDERS="('APPROVED','PARTIAL')";

    public record Allocation(long held,long used,long shortage) {}

    public static Allocation allocate(long required,long available,long reserved) {
        long held=Math.min(required,reserved);
        long used=Math.min(required-held,available);
        return new Allocation(held,used,required-held-used);
    }

    static int shortage(long qty,long issued,long available,long inbound,long prior) {
        long remaining=Math.max(0,qty-issued);
        return Math.toIntExact(allocate(remaining,Math.max(0,available+inbound-prior),0).shortage());
    }

    record Demand(String job,String pool,String product,long qty,long issued,long available,LocalDate due,boolean child) {}
    record Receipt(String pool,LocalDate date,long quantity) {}
    record Readiness(String job_id,String product,int shortage,String ready_on,String reason) {}

    // 计划净缺口仍按原交期统计。试排不能把已逾期但未实收的采购当作今天可用。
    private static class Supply {
        final NavigableMap<LocalDate,Long> inbound=new TreeMap<>();
        final NavigableMap<Long,LocalDate> confirmed=new TreeMap<>();
        long total,dated,prior;
    }
    static List<Readiness> readiness(LocalDate today,List<Demand> demands,List<Receipt> receipts) {
        var pools=new HashMap<String,Supply>();
        for(var receipt:receipts){
            var pool=pools.computeIfAbsent(receipt.pool,k->new Supply());
            pool.total+=receipt.quantity;
            pool.inbound.put(receipt.date,pool.total);
            if(!receipt.date.isBefore(today)){
                pool.dated+=receipt.quantity;
                pool.confirmed.put(pool.dated,receipt.date);
            }
        }
        var result=new ArrayList<Readiness>();
        for(var d:demands){
            var pool=pools.computeIfAbsent(d.pool,k->new Supply());
            var timely=pool.inbound.floorEntry(d.due);
            int gap=shortage(d.qty,d.issued,d.available,timely==null?0:timely.getValue(),pool.prior);
            pool.prior+=d.qty-d.issued;
            long required=pool.prior-d.available;
            var batch=pool.confirmed.ceilingEntry(required);
            var date=required<=0?today:batch==null?null:batch.getValue();
            String reason=date!=null?"":d.child?"子计划放行待确认":"到货待确认";
            result.add(new Readiness(d.job,d.product,gap,date==null?null:date.toString(),reason));
        }
        return result;
    }
}
