package com.zou.blog.security;

import com.zou.blog.config.QiniuCoverProperties;
import com.zou.blog.email.EmailNotificationService;
import com.zou.blog.model.enums.EmailNotificationType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class AdminIpProtectionTest {
    @Test
    void onlyTheLoopbackProxyMaySupplyTheClientAddress() {
        MockHttpServletRequest req=new MockHttpServletRequest();
        req.setRemoteAddr("192.0.2.1");req.addHeader("X-Real-IP","198.51.100.10");
        assertThat(AdminIpProtection.client(req)).isEqualTo("192.0.2.1");
        req.setRemoteAddr("127.0.0.1");assertThat(AdminIpProtection.client(req)).isEqualTo("198.51.100.10");
    }
    @Test
    @EnabledIfSystemProperty(named="admin.test.redis.port", matches="[0-9]+")
    void fifthFailureLocksOnlyItsIpAndOnlyTrafficBansEnqueueAnEmail() {
        LettuceConnectionFactory connection=new LettuceConnectionFactory("127.0.0.1",Integer.getInteger("admin.test.redis.port"));
        connection.afterPropertiesSet();
        try {
            StringRedisTemplate redis=new StringRedisTemplate(connection);
            EmailNotificationService mail=mock(EmailNotificationService.class);
            org.springframework.jdbc.core.JdbcTemplate db=new org.springframework.jdbc.core.JdbcTemplate(
                    new org.springframework.jdbc.datasource.DriverManagerDataSource("jdbc:h2:mem:admin_guard;MODE=MySQL;DB_CLOSE_DELAY=-1","sa",""));
            db.execute("create table blog_admin_ip_guard(ip varchar(45) primary key,failures int default 0,failure_at bigint default 0,login_until bigint default 0,traffic_until bigint default 0)");
            AdminBanStore store=new AdminBanStore(db,mail,new QiniuCoverProperties());
            AdminIpProtection guard=new AdminIpProtection(redis,store);
            String prefix=java.util.UUID.randomUUID().toString();
            String a=prefix+"-a",b=prefix+"-b";
            for(int i=0;i<4;i++) assertThat(guard.failed(a)).isFalse();
            assertThat(guard.authenticated(a)).isTrue();
            for(int i=0;i<4;i++) assertThat(guard.failed(a)).isFalse();
            assertThat(guard.failed(a)).isTrue();
            guard=new AdminIpProtection(redis,new AdminBanStore(db,mail,new QiniuCoverProperties()));
            assertThat(guard.check(a,false,true)).isBetween(86395L,86400L);
            assertThat(guard.authenticated(a)).isFalse();assertThat(guard.authenticated(b)).isTrue();verifyNoInteractions(mail);
            for(int i=0;i<120;i++)assertThat(guard.check(b,false,false)).isZero();
            assertThat(guard.check(b,false,false)).isBetween(86395L,86400L);
            assertThat(guard.check(b,true,false)).isPositive();

            verify(mail,times(1)).enqueue(anyString(),eq(EmailNotificationType.ADMIN_IP_BANNED),isNull(),anyString(),anyString(),contains(b));
        } finally {connection.destroy();}
    }
}
