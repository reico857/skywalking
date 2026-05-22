# GraphQL Query Test Suite

This test suite covers the GraphQL query resolvers for SkyWalking OAP, focusing on potential consistency issues between UI and backend, especially around trace, metrics, and topology queries.

## Test Files

1. **GraphQLQueryTestBase.java** - Base class with common utilities and mocks
2. **TraceQueryTest.java** - Tests for Trace query resolver
3. **MetricsQueryTest.java** - Tests for Metrics query resolver  
4. **TopologyQueryTest.java** - Tests for Topology query resolver
5. **GraphQLEdgeCaseTest.java** - Comprehensive edge case tests

## Key Scenarios Covered

### 1. Trace Query Tests
- ✅ Basic trace query with normal data
- ✅ Empty storage/empty list response
- ✅ Single trace query
- ✅ Service and endpoint filtering
- ✅ Trace ID lookup
- ✅ Tag-based filtering
- ✅ Duration range filtering

### 2. Metrics Query Tests
- ✅ Read metrics single value
- ✅ Time-series values
- ✅ Boundary time conditions (start == end)
- ✅ Labeled metrics (service instance dimension)
- ✅ Heatmap queries
- ✅ Gap filling in time series
- ✅ Aggregation across time buckets

### 3. Topology Query Tests
- ✅ Global topology
- ✅ Service-specific topology
- ✅ Service instance topology
- ✅ Endpoint dependencies
- ✅ Process topology
- ✅ Layer filtering
- ✅ Short time window queries

### 4. Edge Cases (10+ scenarios)
1. **startTime == endTime** - Exact time match queries
2. **Storage returns null** - Handling null instead of empty list
3. **Trace exists but filtered by endpoint** - Endpoint filter edge case
4. **Deleted instance metrics** - Metrics for deleted resources
5. **Very large time range** - 1 year queries
6. **Partial/missing fields** - Incomplete data structures
7. **Out-of-order data** - Unordered time series
8. **Future time queries** - Queries in future
9. **Very short time range** - 1ms duration
10. **Multiple empty responses** - Stability over repeated empty calls

## Mock Storage Design

The test suite uses Mockito to mock:
- **ModuleManager** - SkyWalking module system
- **TraceQueryService** - Trace query service
- **MetricsQueryService** - Metrics query service  
- **TopologyQueryService** - Topology query service

### Mock Scenarios Supported
- Normal data response with valid structures
- Empty list/empty object responses
- Partial data with missing fields
- Custom edge case behavior (null returns, out-of-order, etc.)

## Test Data Construction

The tests include utilities for:
- Creating mock `Duration` objects with specific time ranges
- Building mock `TraceBrief` with configurable trace count
- Generating `MetricsValues` with time points
- Constructing `Topology` with nodes and calls

## How to Run

```bash
# From project root
cd oap-server/server-query-plugin/query-graphql-plugin
mvn test
```

## Test Structure Conventions

- All tests follow the AAA pattern (Arrange-Act-Assert)
- Tests use Mockito for mocking dependencies
- AssertJ for fluent assertions
- Parameterized tests for varied inputs

## Areas for Future Extension

- Integration tests with actual storage implementation
- Performance testing for large query result sets
- Concurrent query tests to check thread safety
- More complex topology dependency scenarios
- Combined trace + metrics query consistency tests
