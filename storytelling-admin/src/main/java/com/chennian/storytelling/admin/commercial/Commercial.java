package com.chennian.storytelling.admin.commercial;

import com.chennian.security.admin.util.SecurityUtils;
import com.chennian.storytelling.common.exception.ServiceException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

final class Commercial {
    private Commercial() {}

    static long actor() { return SecurityUtils.getUserId(); }

    static void check(boolean ok,String message) {
        if (!ok) throw new ServiceException(message);
    }

    static String text(String s,int limit) {
        var result=Objects.toString(s,"").strip();
        check(result.length()<=limit,"输入内容过长");
        return result;
    }

    static String required(String s,int limit) {
        var result=text(s,limit);
        check(!result.isEmpty(),"请填写必填内容");
        return result;
    }

    static String phone(String raw) {
        var phone=text(raw,50).replaceAll("[()（）\\s-]","");
        check(phone.matches("\\+?[0-9]{5,27}"),"请填写有效的电话号码");
        return phone;
    }

    static String no(String prefix,UUID id) {
        check(id!=null,"请提供单据编号");
        return prefix+id.toString().replace("-","").substring(0,16).toUpperCase(Locale.ROOT);
    }

    static void money(BigDecimal value) {
        check(value!=null && value.scale()<=2 && value.signum()>=0 && value.compareTo(new BigDecimal("1E14"))<0,
                "金额需非负，最多两位小数");
    }

    static LocalDate today(JdbcTemplate db) {
        return db.queryForObject("SELECT CURRENT_DATE", LocalDate.class);
    }

    static <T> T single(List<T> rows) {
        check(rows.size()==1,"记录不存在或已失效，请刷新后重试");
        return rows.getFirst();
    }

    static void lockCustomer(JdbcTemplate db,long customer) {
        single(db.queryForList("SELECT customer_id FROM erp_customer WHERE customer_id=? AND status=1 FOR UPDATE",Long.class,customer));
    }

    static void activity(JdbcTemplate db,String lead,String event,String note,LocalDate next) {
        db.update("INSERT INTO erp_crm_activity(lead_id,actor_id,event_type,note,follow_on) VALUES(?,?,?,?,?)",
                lead,actor(),event,note,next);
    }

    static long number(Map<String,Object> row,String key) {
        return ((Number)row.get(key)).longValue();
    }
}
