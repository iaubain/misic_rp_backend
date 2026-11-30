package rw.misic.parkingmanager.utilities.query;

public enum FilterOperator {
    EQ,
    NEQ,
    GT,
    GTE,
    LT,
    LTE,
    LIKE,
    NOT_LIKE,
    STARTS_WITH,
    ENDS_WITH,
    CONTAINS,
    IN,
    NOT_IN,
    BETWEEN,
    IS_NULL,
    IS_NOT_NULL,

    /**
     * JSON-path operators. Field uses "{jsonColumn}.{dot.path.inside.the.document}" syntax.
     * Example: field="deployment.zone.id" → JSON_VALUE(deployment, '$.zone.id').
     * Values are compared as strings (JSON_VALUE returns scalar text). Both H2 and MariaDB
     * support JSON_VALUE natively.
     */
    JSON_EQ,
    JSON_NEQ,
    JSON_LIKE,
    JSON_CONTAINS
}
