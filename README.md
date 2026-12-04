# Transaction Ledger

A service for recording money transfers and looking them up later

## What it does (CRUD)

- **Accounts**: people create an account and sign in with a username and password.
- **Recording transactions**: each transaction has an amount, a currency, a short description, and the bank account number (IBAN) of the other party.
- **Viewing transactions**: people can list their own transactions, newest first, filter them by date, and look one up by its ID.
- **Reversing a transaction**: if a transaction was a mistake, it can be cancelled by recording a matching reversal. The original stays on record, marked as reversed, so the history shows exactly what happened.
- **Deleting a transaction**: a transaction that's no longer needed can be removed. If it has been reversed, the reversal must be deleted first.

## Checks on every transaction

Before anything is saved, the service checks that:

- the amount is above zero, has at most 2 decimals, and isn't unrealistically large
- the currency is a real 3-letter code, such as `EUR`, `USD` or `JOR`
- the description isn't empty
- the IBAN is a correctly formed bank account number. IBANs contain built-in check digits, so a single mistyped character is usually caught

If something is wrong, nothing is saved, and the reply says which details need fixing

## Protection against duplicates (Idempotent APIs)

A payment request can be sent twice if someone clicks twice or a connection drops and the request is retried. To prevent the same payment being recorded twice, the sending software can attach a unique reference to each request. If the same reference arrives again, the service returns the original transaction instead of creating a second one. This holds even when both copies arrive at the same moment.

## Built-in documentation

For swagger here is the url <http://localhost:8080/swagger-ui.html>

## Starting the service

Read the below assuming you have docker dekstop installed.

1. Open the project folder in File Explorer.
2. Click the address bar, type `cmd` and press Enter. 
3. Type this and press Enter:

   ```
   docker compose up --build -d
   ```

The first time, this takes a few minutes while it downloads what it needs. Later starts are much faster.

The service is now running at <http://localhost:8080>.

### Stopping the service

In the same cmd window:

```
docker compose down
```

All accounts and transactions are kept, and they'll be there the next time it starts.

To delete everything and start fresh:

```
docker compose down -v
```

## Postman

- **Postman**: import `postman/postman_collection.json` and run it from top to bottom
