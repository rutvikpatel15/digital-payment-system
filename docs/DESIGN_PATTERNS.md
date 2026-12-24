# Patterns

MoneyPolicy isolates pure business rules. Constructor injection supplies JdbcTemplate and TransactionTemplate. The transactional outbox persists intent before delivery. LocalEvents uses competing consumers. ProfileService uses cache-aside with eviction after commit. The optional service modules use JPA repositories.
