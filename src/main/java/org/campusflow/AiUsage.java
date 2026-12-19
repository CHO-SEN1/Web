package org.campusflow;

import static org.campusflow.Inputs.*;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDateTime;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@Component
final class AiUsage {
    private final Db db;
    private final TransactionTemplate transaction;
    private final int dailyRequests;
    private final int dailyTokens;

    AiUsage(Db db,PlatformTransactionManager manager,
            @Value("${campusflow.ai.daily-requests}") int dailyRequests,
            @Value("${campusflow.ai.daily-tokens}") int dailyTokens) {
        this.db=db;
        this.transaction=new TransactionTemplate(manager);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.dailyRequests=Math.max(1,dailyRequests);
        this.dailyTokens=Math.max(1000,dailyTokens);
    }

    record Reservation(String id,String actor,String model,LocalDateTime time) {}

    String actor() {
        var attrs=RequestContextHolder.getRequestAttributes();
        if(!(attrs instanceof ServletRequestAttributes web)) throw forbidden();
        var session=web.getRequest().getSession(false);
        if(session==null||session.getAttribute("user")==null) throw forbidden();
        return session.getAttribute("user").toString();
    }

    Reservation reserve(String actor,String model,String purpose,int estimatedTokens) {
        return transaction.execute(status->{
            exists(db.one("SELECT id FROM users WHERE id=? FOR UPDATE",actor));
            var row=today(actor);
            if(number(row,"requests")>=dailyRequests||number(row,"total_tokens")+estimatedTokens>dailyTokens)
                throw new Problem(HttpStatus.TOO_MANY_REQUESTS,"今日 AI 使用额度已达上限，请明天再试");
            String id=Db.id();
            db.exec("INSERT INTO ai_usage_events(id,account_id,model,purpose,state) VALUES(?,?,?,?,'running')",id,actor,model,purpose);
            return new Reservation(id,actor,model,Db.now());
        });
    }

    void finish(Reservation reservation,JsonNode usage,boolean success) {
        Integer input=token(usage,"prompt_tokens"),output=token(usage,"completion_tokens");
        Integer hit=token(usage,"prompt_cache_hit_tokens"),miss=token(usage,"prompt_cache_miss_tokens");
        Integer reasoning=token(usage==null?null:usage.path("completion_tokens_details"),"reasoning_tokens");
        BigDecimal estimate=estimate(reservation,input,output,hit,miss);
        transaction.executeWithoutResult(status->db.exec("""
            UPDATE ai_usage_events SET state=?,input_tokens=?,output_tokens=?,cache_hit_tokens=?,cache_miss_tokens=?,
            reasoning_tokens=?,estimated_cost=? WHERE id=?
            """,success?"success":"failed",input,output,hit,miss,reasoning,estimate,reservation.id()));
    }

    Map<String,Object> summary(String actor) {
        var row=today(actor);
        return Map.of("requests",number(row,"requests"),"totalTokens",number(row,"total_tokens"),
            "inputTokens",number(row,"input_tokens"),"outputTokens",number(row,"output_tokens"),
            "unknownUsage",number(row,"unknown_usage"),"estimatedCost",row.get("cost"),
            "requestLimit",dailyRequests,"tokenLimit",dailyTokens);
    }

    private Map<String,Object> today(String actor) {
        return db.one("""
            SELECT COUNT(*) AS requests,COALESCE(SUM(input_tokens),0) AS input_tokens,
            COALESCE(SUM(output_tokens),0) AS output_tokens,
            COALESCE(SUM(COALESCE(input_tokens,0)+COALESCE(output_tokens,0)),0) AS total_tokens,
            COALESCE(SUM(CASE WHEN input_tokens IS NULL OR output_tokens IS NULL THEN 1 ELSE 0 END),0) AS unknown_usage,
            COALESCE(SUM(estimated_cost),0) AS cost
            FROM ai_usage_events WHERE account_id=? AND created>=?
            """,actor,Db.today().atStartOfDay());
    }

    private static long number(Map<String,Object> row,String name) { return ((Number)row.get(name)).longValue(); }

    private static Integer token(JsonNode usage,String name) {
        if(usage==null) return null;
        var field=usage.path(name);
        return field.isIntegralNumber()&&field.canConvertToInt()&&field.intValue()>=0?field.intValue():null;
    }

    // DeepSeek Flash published CNY rates, weekday peak estimate; holidays and provider discounts may differ.
    private static BigDecimal estimate(Reservation reservation,Integer input,Integer output,Integer hit,Integer miss) {
        if(!"deepseek-flash".equals(reservation.model())||input==null||output==null) return null;
        if(hit==null) hit=0;
        if(miss==null) miss=Math.max(0,input-hit);
        var day=reservation.time().getDayOfWeek();
        int hour=reservation.time().getHour();
        boolean peak=day!=DayOfWeek.SATURDAY&&day!=DayOfWeek.SUNDAY&&(hour>=9&&hour<12||hour>=14&&hour<18);
        return BigDecimal.valueOf(hit).multiply(new BigDecimal(peak?"0.04":"0.02"))
            .add(BigDecimal.valueOf(miss).multiply(BigDecimal.valueOf(peak?2:1)))
            .add(BigDecimal.valueOf(output).multiply(BigDecimal.valueOf(peak?8:4)))
            .divide(BigDecimal.valueOf(1000000),8,RoundingMode.HALF_UP);
    }
}
