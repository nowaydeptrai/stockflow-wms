CREATE TABLE goods_receipt_posting_operations (
    receipt_id bigint PRIMARY KEY REFERENCES goods_receipts(id),
    operation_uuid uuid NOT NULL UNIQUE CHECK (operation_uuid <> '00000000-0000-0000-0000-000000000000'),
    admitted_version bigint NOT NULL CHECK (admitted_version >= 0),
    canonical_version integer NOT NULL CHECK (canonical_version > 0),
    request_sha256 bytea NOT NULL CHECK (octet_length(request_sha256) = 32),
    context_sha256 bytea NOT NULL CHECK (octet_length(context_sha256) = 32),
    posted_at timestamptz NOT NULL,
    posted_version bigint NOT NULL CHECK (posted_version > admitted_version AND posted_version - admitted_version = 1),
    original_result jsonb NOT NULL CHECK (
        jsonb_typeof(original_result) = 'object' AND original_result ? 'fulfillment'
        AND original_result ? 'movements' AND jsonb_typeof(original_result -> 'movements') = 'array'
        AND jsonb_array_length(original_result -> 'movements') > 0
        AND jsonb_typeof(original_result -> 'fulfillment') = 'object'
    )
);

CREATE TRIGGER goods_receipt_posting_operations_append_only
BEFORE UPDATE OR DELETE OR TRUNCATE ON goods_receipt_posting_operations
FOR EACH STATEMENT EXECUTE FUNCTION reject_history_change();
