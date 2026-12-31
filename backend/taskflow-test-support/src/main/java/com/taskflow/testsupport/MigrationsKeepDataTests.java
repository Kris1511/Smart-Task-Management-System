package com.taskflow.testsupport;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;

/**
 * Applies the service's migrations one after the other to a database that is in use: after each one, rows are added as that
 * version would have them ({@code src/test/resources/migration-data/V4.sql}), and the next one must keep every value of
 * every row. A new table without such rows fails the test, so a later migration of it is tested too.
 */
public abstract class MigrationsKeepDataTests {

	private static final String HISTORY = "flyway_schema_history";

	/** The rows of a table, by column names. */
	private record Rows(List<String> columns, List<List<Object>> values) {
	}

	/** For what a migration did to existing rows on purpose. */
	protected void checkResult(JdbcTemplate db) {
	}

	@Test
	void everyMigrationKeepsTheRowsThatAreThere() {
		DataSource dataSource = TestcontainersConfiguration.newDatabase();
		JdbcTemplate db = new JdbcTemplate(dataSource);
		List<MigrationVersion> versions = Stream.of(flyway(dataSource, null).info().all()).map(MigrationInfo::getVersion).toList();
		assertThat(versions).isNotEmpty();

		for (MigrationVersion version : versions) {
			Map<String, Rows> before = snapshot(db);
			assertThat(flyway(dataSource, version).migrate().migrationsExecuted).isEqualTo(1);
			before.forEach((table, rows) -> assertThat(read(db, table, rows.columns()).values())
					.as("rows of %s after V%s", table, version).containsAll(rows.values()));

			ClassPathResource more = new ClassPathResource("migration-data/V" + version + ".sql");
			if (more.exists()) {
				new ResourceDatabasePopulator(false, false, "UTF-8", more).execute(dataSource);
			}
			snapshot(db).forEach((table, rows) -> assertThat(rows.values())
					.as("Rows of %s, to try later migrations with. Add some in migration-data/V%s.sql", table, version).isNotEmpty());
		}
		checkResult(db);
		assertThat(flyway(dataSource, null).migrate().migrationsExecuted).as("nothing left to do").isZero();
		flyway(dataSource, null).validate();
	}

	/** Up to and including the version; null = all. */
	private static Flyway flyway(DataSource dataSource, MigrationVersion target) {
		return Flyway.configure().dataSource(dataSource).locations("classpath:db/migration")
				.target(target == null ? MigrationVersion.LATEST : target).load();
	}

	private static Map<String, Rows> snapshot(JdbcTemplate db) {
		Map<String, Rows> tables = new LinkedHashMap<>();
		for (String table : db.queryForList("SELECT table_name FROM information_schema.tables WHERE table_schema = DATABASE() "
				+ "AND table_name <> ? ORDER BY table_name", String.class, HISTORY)) {
			tables.put(table, read(db, table, db.queryForList("SELECT column_name FROM information_schema.columns "
					+ "WHERE table_schema = DATABASE() AND table_name = ? ORDER BY ordinal_position", String.class, table)));
		}
		return tables;
	}

	private static Rows read(JdbcTemplate db, String table, List<String> columns) {
		return new Rows(columns, db.query("SELECT " + String.join(", ", columns) + " FROM " + table, (row, i) -> {
			List<Object> values = new ArrayList<>();
			for (String column : columns) {
				values.add(row.getString(column));
			}
			return values;
		}));
	}
}
