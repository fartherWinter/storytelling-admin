package com.chennian.storytelling.admin.controller;

import com.chennian.storytelling.common.exception.ServiceException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import static java.math.BigDecimal.ZERO;

/** Pure daily simulation. Inputs are relative to the stored cutoff, never the wall clock. */
final class BusinessProjection {
    record Shock(int demandPct,int pricePct,int supplyDays,int rejectPct,int collectionDays){
        static final Shock BASE=new Shock(0,0,0,0,0);
        void validate(){
            if(demandPct< -100||demandPct>300||pricePct< -100||pricePct>300||supplyDays<0||supplyDays>90
                    ||rejectPct<0||rejectPct>100||collectionDays<0||collectionDays>90)throw new ServiceException("请检查增长率、损耗率和延期天数");
        }
    }
    record Flow(int day, BigDecimal amount){}
    record Item(String key,String document,String kind,int day,int due,long qty,long held,BigDecimal price,BigDecimal cost){}
    record Snapshot(String date, BigDecimal cash, Map<String,Long> available,List<Flow> flows,List<Item> items){}
    record Day(int day,BigDecimal net,BigDecimal cash,long shortage,BigDecimal margin){}
    record Result(BigDecimal minimum,BigDecimal gap,long shortage,int delayed,BigDecimal margin,BigDecimal revenue,
                  BigDecimal purchases,List<Day> days,List<String> risks){}
    static BigDecimal money(BigDecimal value){return value.setScale(2,RoundingMode.HALF_UP);}
    static Result run(Snapshot s,int horizon,Shock shock){
        shock.validate();
        if(!Set.of(7,30,90).contains(horizon))throw new ServiceException("推演周期应为 7、30 或 90 天");
        Map<String,Long> stock=new HashMap<>(s.available);
        Map<Integer,BigDecimal> ledger=new HashMap<>();
        for(Flow f:s.flows)ledger.merge(Math.max(0,f.day)+(f.amount.signum()>0?shock.collectionDays:0),f.amount,BigDecimal::add);
        BigDecimal cash=s.cash,minimum=cash,margin=ZERO,revenue=ZERO,purchases=ZERO;
        BigDecimal priceFactor=BigDecimal.valueOf(100L+shock.pricePct,2);
        long shortage=0;
        var days=new ArrayList<Day>();
        var risks=new LinkedHashSet<String>();
        var events=new TreeMap<Integer,List<Item>>();
        for(var i:s.items){
            int day=Math.max(0,i.day)+(i.kind.equals("PURCHASE")?shock.supplyDays:0);
            events.computeIfAbsent(day,k->new ArrayList<>()).add(i);
        }
        for(int d=0;d<horizon;d++){
            // Receive first. Do not count the same reserved units against available stock twice.
            var today=events.getOrDefault(d,List.of());
            for(Item i:today)if(i.kind.equals("PURCHASE")){
                stock.merge(i.key,i.qty,Long::sum);
                BigDecimal amount=money(i.price.multiply(priceFactor).multiply(BigDecimal.valueOf(i.qty)));
                purchases=purchases.add(amount);
                ledger.merge(Math.max(d,i.due),amount.negate(),BigDecimal::add);
            }
            Set<String> blocked=new HashSet<>();
            for(Item i:today)if(i.kind.equals("NEED")){
                long used=Math.min(i.qty,stock.getOrDefault(i.key,0L));
                stock.merge(i.key,-used,Long::sum);
                if(used<i.qty){blocked.add(i.document);risks.add(i.document);shortage+=i.qty-used;}
            }
            for(Item i:today)if(i.kind.equals("MAKE")&&!blocked.contains(i.document))
                stock.merge(i.key,i.qty*(100-shock.rejectPct)/100,Long::sum);
            for(Item i:today)if(i.kind.equals("SALE")){
                long required=(i.qty*(100+shock.demandPct)+99)/100;
                long reserved=Math.min(required,i.held);
                long used=Math.min(required-reserved,stock.getOrDefault(i.key,0L));
                stock.merge(i.key,-used,Long::sum);
                long fulfilled=used+reserved;
                if(fulfilled<required){shortage+=required-fulfilled;risks.add(i.document);}
                BigDecimal amount=i.price.multiply(BigDecimal.valueOf(fulfilled));
                revenue=revenue.add(amount);
                margin=margin.add(amount.subtract(money(i.cost.multiply(priceFactor).multiply(BigDecimal.valueOf(fulfilled)))));
                ledger.merge(Math.max(d,i.due)+shock.collectionDays,amount,BigDecimal::add);
            }
            var net=ledger.getOrDefault(d,ZERO);
            if(cash!=null){cash=cash.add(net);minimum=minimum.min(cash);}
            days.add(new Day(d+1,net,cash,shortage,margin));
        }
        return new Result(minimum,minimum==null?null:minimum.negate().max(ZERO),shortage,risks.size(),margin,revenue,purchases,days,risks.stream().limit(100).toList());
    }
}
