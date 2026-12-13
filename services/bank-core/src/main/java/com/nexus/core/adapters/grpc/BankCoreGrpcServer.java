package com.nexus.core.adapters.grpc;

import com.nexus.core.common.CoreException;
import com.nexus.core.gen.v2.AccountOverviewRequest;
import com.nexus.core.gen.v2.AccountOverviewResponse;
import com.nexus.core.gen.v2.BankCoreInternalServiceGrpc;
import com.nexus.core.gen.v2.CardLimitDraftRequest;
import com.nexus.core.gen.v2.CardStatusDraftRequest;
import com.nexus.core.gen.v2.DraftActionResponse;
import com.nexus.core.gen.v2.ListVirtualCardsRequest;
import com.nexus.core.gen.v2.ListVirtualCardsResponse;
import com.nexus.core.gen.v2.LookupAccountRequest;
import com.nexus.core.gen.v2.LookupAccountResponse;
import com.nexus.core.gen.v2.ProvisionAccountRequest;
import com.nexus.core.gen.v2.ProvisionAccountResponse;
import com.nexus.core.gen.v2.TransferDraftRequest;
import com.nexus.core.ledger.api.LedgerPort;
import com.nexus.core.ledger.api.ProvisionResult;
import com.nexus.core.ledger.domain.Account;
import com.nexus.core.risk.api.RiskLimitPort;
import io.grpc.Status;
import io.grpc.stub.StreamObserver;
import net.devh.boot.grpc.server.service.GrpcService;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.UUID;

@GrpcService
public class BankCoreGrpcServer extends BankCoreInternalServiceGrpc.BankCoreInternalServiceImplBase {

    private final LedgerPort ledgerPort;
    private final RiskLimitPort riskLimitPort;
    private final TransactionTemplate transactionTemplate;

    public BankCoreGrpcServer(
            LedgerPort ledgerPort,
            RiskLimitPort riskLimitPort,
            TransactionTemplate transactionTemplate
    ) {
        this.ledgerPort = ledgerPort;
        this.riskLimitPort = riskLimitPort;
        this.transactionTemplate = transactionTemplate;
    }

    @Override
    public void provisionUserAccount(
            ProvisionAccountRequest request,
            StreamObserver<ProvisionAccountResponse> responseObserver
    ) {
        UUID userId;
        try {
            userId = UUID.fromString(request.getUserId());
        } catch (IllegalArgumentException ex) {
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription("Invalid user_id UUID").asRuntimeException());
            return;
        }

        if (request.getFullName().isBlank()) {
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription("full_name is required").asRuntimeException());
            return;
        }

        try {
            ProvisionResult result = transactionTemplate.execute(status -> {
                ProvisionResult provisioned = ledgerPort.provisionCasaAccount(userId, request.getFullName().trim());
                riskLimitPort.initializeDefaultLimits(provisioned.account().id());
                return provisioned;
            });

            responseObserver.onNext(ProvisionAccountResponse.newBuilder()
                    .setAccountId(result.account().id().toString())
                    .setAccountNumber(result.account().accountNumber())
                    .setAlreadyExisted(result.alreadyExisted())
                    .build());
            responseObserver.onCompleted();
        } catch (CoreException ex) {
            responseObserver.onError(Status.INTERNAL.withDescription(ex.getMessage()).asRuntimeException());
        }
    }

    @Override
    public void getAccountOverview(
            AccountOverviewRequest request,
            StreamObserver<AccountOverviewResponse> responseObserver
    ) {
        UUID userId;
        try {
            userId = UUID.fromString(request.getUserId());
        } catch (IllegalArgumentException ex) {
            responseObserver.onError(Status.INVALID_ARGUMENT.withDescription("Invalid user_id UUID").asRuntimeException());
            return;
        }

        Account account = ledgerPort.findCasaByUserId(userId).orElse(null);
        if (account == null) {
            responseObserver.onError(Status.NOT_FOUND.withDescription("CASA account not found").asRuntimeException());
            return;
        }

        long dailyRemaining = riskLimitPort.getRemainingDailyLimitVnd(account.id());
        responseObserver.onNext(AccountOverviewResponse.newBuilder()
                .setAccountId(account.id().toString())
                .setAccountNumber(account.accountNumber())
                .setHolderName(account.holderName())
                .setLedgerBalanceVnd(account.ledgerBalance())
                .setHeldBalanceVnd(account.heldBalance())
                .setAvailableBalanceVnd(account.availableBalance())
                .setDailyLimitRemainingVnd(dailyRemaining)
                .build());
        responseObserver.onCompleted();
    }

    @Override
    public void lookupRecipientAccount(
            LookupAccountRequest request,
            StreamObserver<LookupAccountResponse> responseObserver
    ) {
        responseObserver.onError(Status.UNIMPLEMENTED.withDescription("Scheduled for Sprint 2/3").asRuntimeException());
    }

    @Override
    public void listVirtualCards(
            ListVirtualCardsRequest request,
            StreamObserver<ListVirtualCardsResponse> responseObserver
    ) {
        responseObserver.onError(Status.UNIMPLEMENTED.withDescription("Scheduled for Sprint 2/3").asRuntimeException());
    }

    @Override
    public void createTransferDraft(
            TransferDraftRequest request,
            StreamObserver<DraftActionResponse> responseObserver
    ) {
        responseObserver.onError(Status.UNIMPLEMENTED.withDescription("Scheduled for Sprint 2/3").asRuntimeException());
    }

    @Override
    public void toggleVirtualCardDraft(
            CardStatusDraftRequest request,
            StreamObserver<DraftActionResponse> responseObserver
    ) {
        responseObserver.onError(Status.UNIMPLEMENTED.withDescription("Scheduled for Sprint 2/3").asRuntimeException());
    }

    @Override
    public void updateCardLimitDraft(
            CardLimitDraftRequest request,
            StreamObserver<DraftActionResponse> responseObserver
    ) {
        responseObserver.onError(Status.UNIMPLEMENTED.withDescription("Scheduled for Sprint 2/3").asRuntimeException());
    }
}
