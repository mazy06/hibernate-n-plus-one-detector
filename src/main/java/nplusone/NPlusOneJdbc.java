package nplusone;

import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.*;

/**
 * Also records the queries of Spring's JdbcTemplate, NamedParameterJdbcTemplate and JdbcClient, which Hibernate never sees.
 * Spring Boot loads this class by itself. Elsewhere, import it in the test, or call {@link #watch}.
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnClass(name = "org.springframework.jdbc.core.JdbcTemplate")
public class NPlusOneJdbc {
    @Bean static BeanPostProcessor nPlusOneJdbcTemplates() {
        return new BeanPostProcessor() {
            @Override public Object postProcessAfterInitialization(Object bean, String name) { return bean instanceof JdbcTemplate t ? watch(t) : bean; }
        };
    }

    /** @return the same template, whose queries are recorded; calls that it makes to itself count once */
    public static JdbcTemplate watch(JdbcTemplate template) {
        if (AopUtils.isAopProxy(template)) return template;
        ProxyFactory f = new ProxyFactory(template);
        f.setProxyTargetClass(true);
        f.addAdvice((MethodInterceptor) call -> {
            Object[] a = call.getArguments();
            if (a.length > 0 && a[0] instanceof String sql) NPlusOne.record(sql);
            else if (a.length > 0 && a[0] instanceof SqlProvider p) NPlusOne.record(p.getSql());
            return call.proceed();
        });
        return (JdbcTemplate) f.getProxy(template.getClass().getClassLoader());
    }
}
