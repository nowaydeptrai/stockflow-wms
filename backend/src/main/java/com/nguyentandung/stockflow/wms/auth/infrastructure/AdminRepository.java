package com.nguyentandung.stockflow.wms.auth.infrastructure;

import static com.nguyentandung.stockflow.wms.auth.application.AdminModels.*;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.nguyentandung.stockflow.wms.auth.domain.AccountStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class AdminRepository {
    private static final RowMapper<UserSummary> USER = (rs, row) -> readUser(rs);
    private static final RowMapper<RoleSummary> ROLE = (rs, row) ->
            new RoleSummary(rs.getLong("id"), rs.getString("code"), rs.getString("name"));
    private static final RowMapper<PermissionView> PERMISSION = (rs, row) ->
            new PermissionView(rs.getLong("id"), rs.getString("code"), rs.getString("name"));
    private static final String ACCOUNT = "select u.id,u.username,u.status,u.locked_until from users u ";
    private static final String FILTER = """
            where u.deleted_at is null
            and (:search = '' or position(lower(:search) in lower(u.username)) > 0)
            and (:status = '' or u.status = :status)
            and (:role = 0 or exists (select 1 from user_roles r where r.user_id=u.id and r.role_id=:role))
            and (:warehouse = 0 or exists (select 1 from user_warehouse_access w
                where w.user_id=u.id and w.warehouse_id=:warehouse))
            """;
    private final JdbcTemplate jdbc;
    private final NamedParameterJdbcTemplate named;

    public AdminRepository(JdbcTemplate jdbc, NamedParameterJdbcTemplate named) {
        this.jdbc = jdbc;
        this.named = named;
    }

    public long lockAdministration() {
        return jdbc.queryForObject("select id from roles where code='ADMIN' for update", Long.class);
    }

    public long countActiveAdministrators() {
        return jdbc.queryForObject("""
                select count(*) from users u join user_roles ur on ur.user_id=u.id join roles r on r.id=ur.role_id
                where r.code='ADMIN' and u.status='ACTIVE' and u.deleted_at is null
                """, Long.class);
    }

    public UserPage search(String search, AccountStatus status, long role, long warehouse, int page, int size) {
        var params = Map.of("search", search, "status", status == null ? "" : status.name(), "role", role,
                "warehouse", warehouse, "limit", size, "offset", (long) page * size);
        var content = named.query(ACCOUNT + FILTER + " order by lower(u.username), u.id limit :limit offset :offset",
                params, USER);
        long total = named.queryForObject("select count(*) from users u " + FILTER, params, Long.class);
        return new UserPage(content, page, size, total);
    }

    public Optional<UserSummary> user(long id, boolean lock) {
        return jdbc.query(ACCOUNT + " where u.id=? and u.deleted_at is null" + (lock ? " for update" : ""),
                USER, id).stream().findFirst();
    }

    public Optional<Long> userIdByUsername(String username) {
        return jdbc.queryForList("select id from users where username=?", Long.class, username).stream().findFirst();
    }

    public long create(String username, String hash, AccountStatus status, Long actor) {
        return jdbc.queryForObject("""
                insert into users(username,password_hash,status,created_by,updated_by) values (?,?,?,?,?) returning id
                """, Long.class, username, hash, status.name(), actor, actor);
    }

    public void rename(long id, String username, long actor) {
        jdbc.update("update users set username=?,updated_by=?,updated_at=now() where id=?", username, actor, id);
    }

    public void changeStatus(long id, AccountStatus status, long actor) {
        jdbc.update("update users set status=?,updated_by=?,updated_at=now() where id=?", status.name(), actor, id);
    }

    public void resetPassword(long id, String hash, long actor) {
        jdbc.update("""
                update users set password_hash=?,updated_by=?,updated_at=now() where id=?
                """, hash, actor, id);
    }

    public void unlock(long id, long actor) {
        jdbc.update("""
                update users set failed_login_attempts=0,locked_until=null,updated_by=?,updated_at=now()
                where id=?
                """, actor, id);
    }

    public List<RoleSummary> roles() {
        return jdbc.query("select id,code,name from roles order by code,id", ROLE);
    }

    public Optional<RoleSummary> role(long id) {
        return jdbc.query("select id,code,name from roles where id=?", ROLE, id).stream().findFirst();
    }

    public List<RoleSummary> userRoles(long id) {
        return jdbc.query("""
                select r.id,r.code,r.name from roles r join user_roles ur on ur.role_id=r.id
                where ur.user_id=? order by r.code,r.id
                """, ROLE, id);
    }

    public List<PermissionView> permissions() {
        return jdbc.query("select id,code,name from permissions order by code,id", PERMISSION);
    }

    public List<PermissionView> rolePermissions(long id) {
        return jdbc.query("""
                select p.id,p.code,p.name from permissions p join role_permissions rp on rp.permission_id=p.id
                where rp.role_id=? order by p.code,p.id
                """, PERMISSION, id);
    }

    public void replaceRoles(long userId, Set<Long> roleIds) {
        jdbc.update("delete from user_roles where user_id=?", userId);
        jdbc.batchUpdate("insert into user_roles(user_id,role_id) values (?,?)",
                roleIds.stream().map(id -> new Object[] { userId, id }).toList());
    }

    public void replacePermissions(long roleId, Set<Long> permissionIds) {
        jdbc.update("delete from role_permissions where role_id=?", roleId);
        jdbc.batchUpdate("insert into role_permissions(role_id,permission_id) values (?,?)",
                permissionIds.stream().map(id -> new Object[] { roleId, id }).toList());
    }

    private static UserSummary readUser(ResultSet rs) throws SQLException {
        var lockedUntil = rs.getObject("locked_until", OffsetDateTime.class);
        return new UserSummary(rs.getLong("id"), rs.getString("username"),
                AccountStatus.valueOf(rs.getString("status")), lockedUntil == null ? null : lockedUntil.toInstant());
    }
}
