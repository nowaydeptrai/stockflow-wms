CREATE TABLE user_warehouse_access (
    user_id bigint NOT NULL,
    warehouse_id bigint NOT NULL,
    assigned_by bigint NOT NULL,
    assigned_at timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_user_warehouse_access PRIMARY KEY (user_id, warehouse_id),
    CONSTRAINT fk_user_warehouse_access_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_user_warehouse_access_warehouse FOREIGN KEY (warehouse_id) REFERENCES warehouses (id),
    CONSTRAINT fk_user_warehouse_access_assigner FOREIGN KEY (assigned_by) REFERENCES users (id)
);

CREATE INDEX ix_user_warehouse_access_warehouse ON user_warehouse_access (warehouse_id);
CREATE INDEX ix_user_warehouse_access_assigner ON user_warehouse_access (assigned_by);
