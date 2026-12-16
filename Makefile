.PHONY: infra-up infra-down proto go-test go-vet core-test

infra-up:
	docker compose up -d

infra-down:
	docker compose down

proto:
	buf lint
	buf generate

go-vet:
	cd services/go-platform && go vet ./...

go-test:
	cd services/go-platform && go test -race -v ./...

core-test:
	cd services/bank-core && ./gradlew test
