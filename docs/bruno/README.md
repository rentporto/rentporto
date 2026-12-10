# Bruno collection

Open this folder in Bruno 4 ("Open Collection") and choose the environment:

| Environment | API | Administrator password |
|---|---|---|
| `compose` | `http://localhost:8080/api/v1`, with the services running locally | the one of the `dev` profile (`rentporto-admin`) |
| `k3d` | `http://rentporto.local/api/v1` (see `infra/README.md`) | from the `.env` in this folder, which `deploy.sh` writes; `.gitignore` excludes it |

There is one folder per actor: `customer`, `administrator`, `agent`, `fleet-manager` and `pricing-manager`, and a `full-flow` folder that runs a whole rental across the actors. The customer registers themselves and the administrator creates the agent and the two managers, so, in a new environment, run the whole collection first (Run Collection), in order. The requests that create accounts have a fixed `Idempotency-Key`: running the collection again returns the same accounts.

Each folder logs in by itself before a request of its actor when there is no token yet or when it expires within a minute; the Login request of each folder does the same in plain sight. The business requests answer 501 until the story of each endpoint implements it; the test checks that the role of the actor gets through (neither 401 nor 403).

## Full flow

The `full-flow` folder runs a rental from end to end, with no manual step, in a new or a used environment:

1. the administrator creates the staff accounts (the same as the `administrator` folder);
2. the fleet manager registers a vehicle of category `ECMR` at Porto airport (`OPO`), with a new plate on each run, so the category always has one free;
3. the pricing manager sets the daily rate of the category;
4. a new customer registers, with a new email, tax number and driving licence on each run, saves the profile, checks the availability, asks for a quote for tomorrow at 09:00 for three days, and books it with `card_ok`;
5. the agent finds the rental agreement of the reservation and hands the vehicle over, which holds the deposit; the fleet manager reads its odometer; the agent registers the return 420 km later, with a quarter of the tank missing;
6. the customer sees the reservation fulfilled and the receipt: the prepayment and the charges captured from the deposit.

Each request is tagged with its actor (`administrator`, `fleet-manager`, `pricing-manager`, `customer`, `agent`); the script of the folder logs that actor in, sharing the tokens of the staff with their folders. The asynchronous steps are followed, for up to a minute:

- a request that answers 202 (the reservation, the return) is followed by a request to its `Location`, which reads it every second until the status changes (`PENDING_PAYMENT` to `CONFIRMED`, `RETURNED` to `CLOSED`);
- the availability waits for the vehicle to reach the reservations, and the agent waits for the rental agreement that `ReservationConfirmed` creates.

It passes in the `compose` and `k3d` environments; Minikube was replaced by k3d (ADR-16).

## Limits

The gateway accepts 10 logins per minute per IP (ADR-21) and each run of the collection does 6 (the five actors and the customer of the full flow), so two runs in a row within the same minute may get 429 on the login.

## In the terminal

```
cd docs/bruno
npx @usebruno/cli@4.3.0 run --env compose
npx @usebruno/cli@4.3.0 run agent --env k3d
npx @usebruno/cli@4.3.0 run full-flow --env k3d
```

When the gateway runs on another port of the machine (ADR-47), give it to the run: `--env-var baseUrl=http://localhost:18080/api/v1`.

## Other tools

The Bruno collection is the only one kept in the repository.

- **Postman, Insomnia, Hoppscotch:** they import the OpenAPI specification of each service, in `docs/openapi`, with every endpoint and DTO, but without the environments or the automatic login.
- **Full collection in Postman:** in Bruno, "Export" → "Postman Collection". The scripts are translated to the `pm` API of Postman, but check the automatic login.
