Data Quality Sentinel

1. Project Overview

Data Quality Sentinel is a web application that allows users to upload CSV datasets, analyse data quality, define validation rules and identify problematic records.

2. Technology Stack

* Java 17 – Backend programming language.
* Spring Boot – Backend application framework.
* MySQL 8 – Database management system.
* Maven – Dependency management and project building.
* HTML, CSS and JavaScript – Frontend technologies.

3. Prerequisites

Before running the project, install:

* Java Development Kit (JDK) 17
* MySQL Server 8.0 or later
* Visual Studio Code or another Java IDE
* Git

4. Clone the Repository

Open a terminal and run:

git clone https://github.com/jborisade/data-quality-sentinel.git
cd data-quality-sentinel

5. Database Setup

1. Open MySQL Workbench.
2. Connect to your local MySQL server.
3. Create the project database:

CREATE DATABASE data_quality_sentinel;

4. Select the database:

USE data_quality_sentinel;

5. Run the SQL statements in src/main/resources/schema.sql to create the required tables.

6. Configure Database Connection

Open:

src/main/resources/application.properties

Configure your own local MySQL credentials:

spring.application.name=data-quality-sentinel
spring.datasource.url=jdbc:mysql://localhost:3306/data_quality_sentinel
spring.datasource.username=root
spring.datasource.password=${DB_PASSWORD}
spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver

Set the DB_PASSWORD environment variable to your own MySQL password before running the application.

Important: Never commit your MySQL password to GitHub.

7. Run the Application

From the project root folder, run:

Windows PowerShell:

$env:DB_PASSWORD="your_mysql_password"
.\mvnw.cmd spring-boot:run

The application will start using Spring Boot’s configured server port (8080 by default).

Open your browser at:

http://localhost:8080

8. Project Structure

data-quality-sentinel/
│
├── src/
│   ├── main/
│   │   ├── java/
│   │   │   └── com/hackcamp/data_quality_sentinel/
│   │   └── resources/
│   │       ├── application.properties
│   │       └── schema.sql
│   │
│   └── test/
│
├── pom.xml
├── mvnw
├── mvnw.cmd
└── README.md

9. Team Development

All team members should:

1. Accept their GitHub repository invitation.
2. Clone the repository.
3. Install the required software.
4. Configure their own MySQL connection.
5. Pull the latest changes before starting work.
6. Commit and push their changes regularly.

10. Security

* Do not upload database passwords or other secrets to GitHub.
* Use parameterised SQL queries.
* Validate uploaded CSV files.
* Do not trust filenames or CSV headers as SQL identifiers.