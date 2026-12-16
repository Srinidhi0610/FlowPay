# FlowPay – Peer-to-Peer Digital Wallet

A secure peer-to-peer digital wallet application built using **Java, Spring Boot, and PostgreSQL**, enabling users to manage wallets, transfer funds, and track transactions. FlowPay focuses on reliable payment processing, balance validation, user authentication, and persistent financial record management through RESTful APIs.

##  Features

- **User Authentication:** Secure user authentication and access to wallet operations.
- **Wallet Management:** Manage wallet balances and user account information.
- **Peer-to-Peer Transfers:** Transfer funds between users through backend REST APIs.
- **Transaction Processing:** Handle financial transactions with balance validation.
- **Transaction History:** Maintain persistent transaction records for tracking and retrieval.
- **Database Persistence:** Store user, wallet, and transaction information using PostgreSQL.

## Tech Stack

| Technology | Purpose |
|---|---|
| Java | Core application development |
| Spring Boot | Backend development and REST APIs |
| PostgreSQL | Relational database and transaction persistence |
| Maven | Dependency and build management |
| REST APIs | Client-server communication |

##  Application Architecture

FlowPay follows a layered backend architecture:

1. **Controller Layer:** Handles incoming HTTP requests and API endpoints.
2. **Service Layer:** Implements wallet operations, transaction processing, and business logic.
3. **Repository Layer:** Manages database interactions and persistent storage.
4. **Database Layer:** PostgreSQL stores user, wallet, and transaction records.

## ⚙️ Getting Started

### Prerequisites

- Java JDK
- PostgreSQL
- Maven
- Git

### Installation

**1. Clone the repository**

```bash
git clone <YOUR_REPOSITORY_URL>
cd FlowPay
```

**2. Configure PostgreSQL**

Create a PostgreSQL database for the application.

```sql
CREATE DATABASE flowpay;
```

**3. Configure database credentials**

Update the database configuration in `application.properties`:

```properties
spring.datasource.url=jdbc:postgresql://localhost:5432/flowpay
spring.datasource.username=${DB_USERNAME}
spring.datasource.password=${DB_PASSWORD}
```

Configure any additional Spring Boot properties required by your implementation.

**4. Build and run the application**

Using Maven:

```bash
mvn clean install
mvn spring-boot:run
```

Alternatively, use the Maven wrapper if included in the repository:

```bash
./mvnw spring-boot:run
```

##  Transaction Workflow

A typical peer-to-peer transfer follows this workflow:

1. The user initiates a transfer request.
2. The backend authenticates the request.
3. The system validates the sender's available balance.
4. The transfer is processed according to the application's transaction logic.
5. Updated wallet balances and transaction records are persisted in PostgreSQL.
6. The transaction result is returned through the REST API.

**FlowPay** demonstrates backend development, REST API design, relational database management, and financial transaction processing through a peer-to-peer payment application.

**Domain:** FinTech | Digital Payments | Backend Engineering
