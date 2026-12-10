package com.zou.blog.service.impl;

import com.zou.blog.mapper.generator.LinkMapper;
import com.zou.blog.model.domain.Link;
import com.zou.blog.service.FriendApplications;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactoryBuilder;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.InputStream;
import java.sql.Connection;

import static org.assertj.core.api.Assertions.assertThat;

class LinkOrderingTest {
    @Test
    void adminAndPublicListsUsePriorityThenCreationDateAndLegacyId() throws Exception {
        DriverManagerDataSource source = new DriverManagerDataSource(
                "jdbc:h2:mem:link_ordering;MODE=MySQL;DB_CLOSE_DELAY=-1", "sa", "");
        JdbcTemplate db = new JdbcTemplate(source);
        db.execute("CREATE TABLE mayday_link (link_id INT AUTO_INCREMENT PRIMARY KEY, "
                + "link_name VARCHAR(255), link_url VARCHAR(255), link_logo VARCHAR(255), link_describe VARCHAR(255))");
        db.update("INSERT INTO mayday_link (link_name) VALUES ('Site legacy first'), ('Site legacy second')");
        try (Connection connection = source.getConnection()) {
            ScriptUtils.executeSqlScript(connection,
                    new FileSystemResource("db/manual/20261204_friend_link_ordering.sql"));
        }
        Configuration config = new Configuration(new Environment("test", new JdbcTransactionFactory(), source));
        String resource = "mapper-blog/generator/LinkMapper.xml";
        try (InputStream xml = Resources.getResourceAsStream(resource)) {
            new XMLMapperBuilder(xml, config, resource, config.getSqlFragments()).parse();
        }
        try (SqlSession session = new SqlSessionFactoryBuilder().build(config).openSession(true)) {
            LinksServiceImpl service = new LinksServiceImpl();
            ReflectionTestUtils.setField(service, "linkMapper", session.getMapper(LinkMapper.class));

            Link manual = new Link();
            manual.setLinkName("Site manual entry");
            service.save(manual);
            db.execute("CREATE TABLE mayday_link_application (application_id INT PRIMARY KEY, "
                    + "link_name VARCHAR(255), link_url VARCHAR(255), link_logo VARCHAR(255), link_describe VARCHAR(255))");
            db.update("INSERT INTO mayday_link_application VALUES (1, 'Site approved', 'https://example.org/', '', '')");
            assertThat(new FriendApplications(db).review(1, true)).isTrue();

            assertThat(db.queryForObject("SELECT COUNT(*) FROM mayday_link WHERE link_created_at IS NOT NULL", Integer.class))
                    .isEqualTo(2);
            assertThat(service.findLinks()).extracting(Link::getLinkSort).containsExactly(1, 1, 1, 1);
            assertThat(service.findLinks()).extracting(Link::getLinkId).endsWith(2, 1);

            // Make recorded creation times disagree with ID order.
            db.update("UPDATE mayday_link SET link_created_at = '2026-12-01 12:00:00' WHERE link_id = 3");
            db.update("UPDATE mayday_link SET link_created_at = '2026-11-30 12:00:00' WHERE link_id = 4");
            Link edit = new Link();
            edit.setLinkId(1);
            edit.setLinkSort(5);
            service.update(edit);
            assertThat(service.findByLinkId(1).getLinkSort()).isEqualTo(5);
            assertThat(service.findLinks()).extracting(Link::getLinkId).containsExactly(1, 3, 4, 2);
            assertThat(service.findLinks("Site")).extracting(Link::getLinkId).containsExactly(1, 3, 4, 2);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM mayday_link WHERE link_created_at IS NULL", Integer.class))
                    .isEqualTo(2);
        }
    }
}
