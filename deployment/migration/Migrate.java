import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Driver;
import java.util.ArrayList;
import java.util.Properties;
import java.util.jar.JarFile;

/** Infrastructure-only runner: uses the exact accepted JAR's Flyway libraries
 * and migrations, without starting Spring, HTTP, bootstrap or business code. */
public final class Migrate {
    public static void main(String[] args) {
        try {
            String url = required("DB_URL");
            String user = required("DB_USERNAME");
            String password = Files.readString(Path.of(required("DB_PASSWORD_FILE"))).stripTrailing();
            if (!url.startsWith("jdbc:postgresql://") || password.isEmpty()
                    || !user.equals("stockflow_migrator")) throw new IllegalArgumentException();
            Path temporary = Files.createTempDirectory("stockflow-migration-");
            var libraries = new ArrayList<URL>();
            Path migrations = temporary.resolve("migrations");
            Files.createDirectories(migrations);
            try (var jar = new JarFile("/app/app.jar")) {
                for (var entry : jar.stream().toList()) {
                    String name = entry.getName();
                    if (entry.isDirectory()) continue;
                    Path target;
                    if (name.startsWith("BOOT-INF/lib/") && name.endsWith(".jar")) {
                        target = temporary.resolve(Path.of(name).getFileName());
                        libraries.add(target.toUri().toURL());
                    } else if (name.startsWith("BOOT-INF/classes/db/migration/") && name.endsWith(".sql")) {
                        target = migrations.resolve(Path.of(name).getFileName());
                    } else continue;
                    try (var input = jar.getInputStream(entry)) { Files.copy(input, target); }
                }
            }
            try (var loader = new URLClassLoader(libraries.toArray(URL[]::new), ClassLoader.getPlatformClassLoader())) {
                Thread.currentThread().setContextClassLoader(loader);
                Class<?> flyway = Class.forName("org.flywaydb.core.Flyway", true, loader);
                Object config = flyway.getMethod("configure").invoke(null);
                Class<?> type = config.getClass();
                type.getMethod("dataSource", String.class, String.class, String.class).invoke(config, url, user, password);
                type.getMethod("locations", String[].class).invoke(config, (Object) new String[]{"filesystem:" + migrations});
                type.getMethod("cleanDisabled", boolean.class).invoke(config, true);
                type.getMethod("initSql", String.class).invoke(config, "SET ROLE stockflow_owner");
                Object instance = type.getMethod("load").invoke(config);
                flyway.getMethod("migrate").invoke(instance);
                var properties = new Properties();
                properties.setProperty("user", user);
                properties.setProperty("password", password);
                Driver driver = (Driver) Class.forName("org.postgresql.Driver", true, loader).getConstructor().newInstance();
                try (var connection = driver.connect(url, properties); var statement = connection.createStatement()) {
                    statement.execute("SET ROLE stockflow_owner");
                    statement.execute("GRANT SELECT,INSERT,UPDATE,DELETE ON ALL TABLES IN SCHEMA public TO stockflow_runtime");
                    statement.execute("GRANT USAGE,SELECT ON ALL SEQUENCES IN SCHEMA public TO stockflow_runtime");
                    statement.execute("REVOKE ALL ON public.flyway_schema_history FROM stockflow_runtime");
                    statement.execute("GRANT SELECT ON public.flyway_schema_history TO stockflow_runtime");
                }
            }
            System.out.println("Migration and runtime-grant verification completed; no application listener started.");
        } catch (Throwable failure) {
            // Do not print connection strings, secret values or SQL in failure output.
            System.err.println("Migration refused or failed: " + failure.getClass().getSimpleName());
            System.exit(1);
        }
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) throw new IllegalArgumentException();
        return value;
    }
}
