package com.kuklin.manageapp.common;

import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * База для тестов репозиториев на настоящем Postgres: native SQL (ON CONFLICT, условные UPDATE,
 * таймзоны) на H2 не проверить. Схема — миграциями Liquibase, как на проде.
 * Нет Docker — тесты пропускаются, а не падают.
 * <p>
 * Контейнер поднимается заново для каждого класса (@Container на static-поле), а контекст Spring между классами
 * кэшируется — второй класс получил бы контекст с адресом уже остановленного контейнера («Could not open JPA
 * EntityManager»). Поэтому после каждого класса контекст сбрасывается (@DirtiesContext).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
public abstract class PostgresRepositoryTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");
}
