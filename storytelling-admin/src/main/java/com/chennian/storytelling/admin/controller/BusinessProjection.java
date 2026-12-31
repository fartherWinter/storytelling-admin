package com.chennian.storytelling.admin.controller;

import com.chennian.storytelling.common.exception.ServiceException;
import com.chennian.storytelling.admin.operations.MaterialAvailability.Allocation;
import static com.chennian.storytelling.admin.operations.MaterialAvailability.allocate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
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
    record Source(String id,String product,String code,String warehouse,long issued,String purchase,String child){}
    record Item(String key,String document,String kind,int day,int due,long qty,long held,BigDecimal price,BigDecimal cost,Source source){
        Item(String key,String document,String kind,int day,int due,long qty,long held,BigDecimal price,BigDecimal cost){
            this(key,document,kind,day,due,qty,held,price,cost,null);
        }
    }
    record Snapshot(String date, BigDecimal cash, Map<String,Long> available,List<Flow> flows,List<Item> items){}
    record Day(int day,BigDecimal net,BigDecimal cash,long shortage,BigDecimal margin){}
    record Result(BigDecimal minimum,BigDecimal gap,long shortage,int delayed,BigDecimal margin,BigDecimal revenue,
                  BigDecimal purchases,List<Day> days,List<String> risks){}
    record Arrival(String document,String date,long quantity){}
    record Gap(int day,String date,String due,String document,String kind,String key,Source source,
               long required,long available,long held,long allocated,long shortage,List<Arrival> arrivals){}
    record GapPage(int total,List<Gap> rows){}
    record Document(String number,String kind,String key){}
    record Prediction(int day,long quantity){}
    record Analysis(Result result,List<Gap> gaps,Map<Document,Prediction> predictions){
        long expected(Document key,int day){
            var outcome=predictions.get(key);
            return outcome==null||outcome.day>day?0:outcome.quantity;
        }
        GapPage page(int page,int size){
            if(page<1||size<1||size>100)throw new ServiceException("请检查页码和每页条数");
            int from=(int)Math.min((long)(page-1)*size,gaps.size());
            return new GapPage(gaps.size(),gaps.subList(from,Math.min(from+size,gaps.size())));
        }
    }
    static BigDecimal money(BigDecimal value){return value.setScale(2,RoundingMode.HALF_UP);}
    static Result run(Snapshot s,int horizon,Shock shock){
        return simulate(s,horizon,shock,null,null);
    }
    static Analysis analyze(Snapshot s,int horizon,Shock shock){
        var gaps=new ArrayList<Gap>();
        var predictions=new HashMap<Document,Prediction>();
        return new Analysis(simulate(s,horizon,shock,gaps,predictions),gaps,predictions);
    }
    private static Gap gap(LocalDate date,int d,Item i,long available,Allocation a,Map<String,List<Arrival>> arrivals){
        long allocated=a.held()+a.used();
        return new Gap(d+1,date.plusDays(d).toString(),date.plusDays(i.day).toString(),i.document,i.kind,i.key,i.source,
                allocated+a.shortage(),available,a.held(),allocated,a.shortage(),arrivals.getOrDefault(i.key,List.of()));
    }
    private static Result simulate(Snapshot s,int horizon,Shock shock,List<Gap> gaps,Map<Document,Prediction> predictions){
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
        var arrivals=new HashMap<String,List<Arrival>>();
        var date=LocalDate.parse(s.date);
        for(var i:s.items){
            int day=Math.max(0,i.day)+(i.kind.equals("PURCHASE")?shock.supplyDays:0);
            events.computeIfAbsent(day,k->new ArrayList<>()).add(i);
            if(gaps!=null&&i.kind.equals("PURCHASE"))arrivals.computeIfAbsent(i.key,k->new ArrayList<>())
                    .add(new Arrival(i.document,date.plusDays(day).toString(),i.qty));
        }
        for(int d=0;d<horizon;d++){
            // Receive first. Do not count the same reserved units against available stock twice.
            var today=events.getOrDefault(d,List.of());
            for(Item i:today)if(i.kind.equals("PURCHASE")){
                stock.merge(i.key,i.qty,Long::sum);
                if(predictions!=null)predictions.put(new Document(i.document,i.kind,i.key),new Prediction(d+1,i.qty));
                BigDecimal amount=money(i.price.multiply(priceFactor).multiply(BigDecimal.valueOf(i.qty)));
                purchases=purchases.add(amount);
                ledger.merge(Math.max(d,i.due),amount.negate(),BigDecimal::add);
            }
            Set<String> blocked=new HashSet<>();
            for(Item i:today)if(i.kind.equals("NEED")){
                long available=stock.getOrDefault(i.key,0L);
                var allocation=allocate(i.qty,available,0);
                stock.merge(i.key,-allocation.used(),Long::sum);
                if(allocation.shortage()>0){
                    blocked.add(i.document);risks.add(i.document);shortage+=allocation.shortage();
                    if(gaps!=null)gaps.add(gap(date,d,i,available,allocation,arrivals));
                }
            }
            for(Item i:today)if(i.kind.equals("MAKE")&&!blocked.contains(i.document)){
                long output=i.qty*(100-shock.rejectPct)/100;
                stock.merge(i.key,output,Long::sum);
                if(predictions!=null)predictions.put(new Document(i.document,i.kind,i.key),new Prediction(d+1,output));
            }
            for(Item i:today)if(i.kind.equals("SALE")){
                long required=(i.qty*(100+shock.demandPct)+99)/100;
                long available=stock.getOrDefault(i.key,0L);
                var allocation=allocate(required,available,i.held);
                stock.merge(i.key,-allocation.used(),Long::sum);
                long fulfilled=allocation.used()+allocation.held();
                if(predictions!=null)predictions.put(new Document(i.document,i.kind,i.key),new Prediction(d+1,fulfilled));
                if(allocation.shortage()>0){
                    shortage+=allocation.shortage();risks.add(i.document);
                    if(gaps!=null)gaps.add(gap(date,d,i,available,allocation,arrivals));
                }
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
