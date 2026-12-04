# Data Quality Sentinel – Validation

## 1. Overview

The validation module cleans CSV data, identifies incorrect records and provides clear rejection reasons. It is designed to make data quality checks simple and understandable for non-technical users.

## 2. Technology Stack

- Java 17 – Backend programming language.
- Spring Boot – Application framework.
- Apache Commons CSV – CSV processing.
- Maven – Dependency management.
- JUnit – Automated testing.
- MySQL – Database storage.

## 3. Main Features

- Remove unnecessary spaces from CSV values.
- Convert empty values into null.
- Detect rows with incorrect column counts.
- Count cleaned values for each column.
- Identify rejected and clean rows.
- Provide clear rejection reasons.
- Export rejected records as CSV.
- Apply basic spreadsheet formula injection protection.

## 4. Project Structure

Application classes are located in:

`src/main/java/com/hackcamp/data_quality_sentinel/validation/`

- ValueCleaner.java
- RowValidator.java
- CsvValidationService.java
- ValidationResult.java
- RejectedRow.java
- RejectedRowService.java
- CleanRowService.java
- CsvExportService.java

Automated tests are located in:

`src/test/java/com/hackcamp/data_quality_sentinel/validation/`

## 5. Test Data

The `test-data/` folder contains ten sample CSV files covering:

- Clean data.
- Extra spaces.
- Negative numbers.
- Missing values.
- Duplicate records.
- Invalid email addresses.
- Quoted values.
- Broken rows.
- Special characters.
- Empty datasets.

## 6. Running Tests

1. Open the project in IntelliJ IDEA.
2. Reload Maven dependencies.
3. Navigate to the validation test package.
4. Right-click the package and run all tests.

Local test results:

- Total tests: 35
- Passed: 35
- Failed: 0

The validation tests do not require a database connection.

## 7. Security

- Treat CSV contents as data, not executable code.
- Avoid logging sensitive customer information.
- Apply spreadsheet formula protection during CSV export.
- Preserve meaningful data values.
- Do not commit passwords or credentials to GitHub.

## 8. Development Status

The validation, data cleaning, rejected-row processing and CSV export functionality have been implemented and tested locally.

Integration with the CSV import service, MySQL database and reporting interface is pending.