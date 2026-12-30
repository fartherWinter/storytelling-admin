package com.chennian.storytelling.admin.operations;

import java.util.*;
import static com.chennian.storytelling.admin.operations.Operations.require;

/** All quantities are integer pieces; an exploded subassembly consumes only its leaves. */
final class MaterialPlan {
    record Part(long product,int quantity,String mode) {}
    record Requirement(int quantity,String sourceBom) {}
    record Recipe(String id,List<Part> parts) {}
    private final Map<Long,Recipe> graph;
    MaterialPlan(Map<Long,Recipe> graph) { this.graph=graph; }

    void validate(long product) { visit(product,new HashSet<>(),new HashSet<>()); }
    private void visit(long product,Set<Long> path,Set<Long> seen) {
        if(seen.contains(product)) return;
        require(path.add(product),"物料清单包含循环引用");
        require(path.size()<=30,"物料清单层级过深");
        var recipe=graph.get(product);
        if(recipe!=null) for(var part:recipe.parts) {
            require(part.quantity>0 && Set.of("BUY","MAKE","EXPLODE").contains(part.mode),"请核对物料来源及数量");
            require("BUY".equals(part.mode)||graph.containsKey(part.product),"自制或展开的物料须先发布物料清单");
            visit(part.product,path,seen);
        }
        path.remove(product); seen.add(product);
    }
    Map<Long,Requirement> explode(long product,int quantity) {
        validate(product);
        require(graph.containsKey(product)&&quantity>0,"请选择物料清单和生产数量");
        var result=new TreeMap<Long,Requirement>();
        var cache=new HashMap<Long,Map<Long,Requirement>>();
        for(var e:unit(product,cache).entrySet()) combine(result,e.getKey(),e.getValue(),quantity);
        return result;
    }
    private Map<Long,Requirement> unit(long product,Map<Long,Map<Long,Requirement>> cache) {
        if(cache.containsKey(product)) return cache.get(product);
        var result=new HashMap<Long,Requirement>();
        for(var part:graph.get(product).parts) {
            if("EXPLODE".equals(part.mode)) {
                for(var e:unit(part.product,cache).entrySet()) combine(result,e.getKey(),e.getValue(),part.quantity);
            } else {
                var source="MAKE".equals(part.mode)?graph.get(part.product).id:null;
                combine(result,part.product,new Requirement(part.quantity,source),1);
            }
        }
        cache.put(product,result);
        return result;
    }
    private static void combine(Map<Long,Requirement> totals,long product,Requirement entry,int multiplier) {
        var previous=totals.getOrDefault(product,new Requirement(0,entry.sourceBom));
        require(Objects.equals(previous.sourceBom,entry.sourceBom),"同一种物料不能同时自制和外购");
        long sum=previous.quantity+(long)entry.quantity*multiplier;
        require(sum>0&&sum<=Integer.MAX_VALUE,"物料需求数量超限");
        totals.put(product,new Requirement((int)sum,entry.sourceBom));
    }
}
