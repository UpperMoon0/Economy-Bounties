package com.nstut.economybounties.minecraft;

import com.nstut.economy.api.DurablePayments;
import com.nstut.economy.api.EconomyApi;
import com.nstut.economy.api.EconomyId;
import com.nstut.economy.api.ITransactionContext;
import com.nstut.economybounties.api.EscrowProvider;
import com.nstut.economybounties.data.LegacyEconomyOperations;
import com.nstut.economybounties.api.RewardProvider;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Economy public-API-only money adapter with durable operation idempotency. */
public final class EconomyMoneyAdapter implements EscrowProvider, RewardProvider {
    private static final EconomyId FUND = EconomyId.of("economy_bounties", "bounty_fund");
    private static final EconomyId PAYOUT = EconomyId.of("economy_bounties", "bounty_reward");
    private static final EconomyId REFUND = EconomyId.of("economy_bounties", "bounty_refund");
    private final LegacyEconomyOperations operations;

    public EconomyMoneyAdapter(java.nio.file.Path legacyJournal) {
        operations = new LegacyEconomyOperations(legacyJournal, DurablePayments::completed);
    }

    public EconomyMoneyAdapter() {
        this(EconomyBountiesRuntime.server().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT)
                .resolve("data").resolve(EconomyBountiesRuntime.MOD_ID).resolve("economy_operations.json"));
    }

    @Override
    public java.util.Optional<Boolean> funded(UUID bountyId) {
        if (!EconomyApi.isReady()) return java.util.Optional.empty();
        return java.util.Optional.of(operations.completed(operationId(bountyId, "fund")));
    }

    @Override
    public EscrowProvider.Result fund(UUID bountyId, UUID creatorId, BigDecimal amount, Map<String, String> metadata) {
        if (!EconomyApi.isReady()) return EscrowProvider.Result.failure("Economy API is not ready");
        return transfer(creatorId, null, amount, operationId(bountyId, "fund"), FUND,
                "Fund player bounty", creatorId.toString(), metadata);
    }

    @Override
    public EscrowProvider.Result payout(UUID bountyId, UUID claimantId, BigDecimal amount, Map<String, String> metadata) {
        if (!EconomyApi.isReady()) return EscrowProvider.Result.failure("Economy API is not ready");
        return transfer(null, claimantId, amount, operationId(bountyId, "payout"), PAYOUT,
                "Pay player bounty", bountyId.toString(), metadata);
    }

    @Override
    public EscrowProvider.Result refund(UUID bountyId, UUID creatorId, BigDecimal amount, Map<String, String> metadata) {
        if (!EconomyApi.isReady()) return EscrowProvider.Result.failure("Economy API is not ready");
        return transfer(null, creatorId, amount, operationId(bountyId, "refund"), REFUND,
                "Refund player bounty", bountyId.toString(), metadata);
    }

    @Override
    public RewardProvider.PayoutResult payout(RewardProvider.RewardContext reward) {
        Objects.requireNonNull(reward, "reward");
        if (reward.currencyAmount().signum() <= 0) return RewardProvider.PayoutResult.success("none");
        if (!EconomyApi.isReady()) return RewardProvider.PayoutResult.failure("Economy API is not ready");
        UUID txId = reward.payoutKey();
        Map<String, String> metadata = new java.util.LinkedHashMap<>(reward.metadata());
        metadata.put("economy_bounties:payout_key", reward.payoutKey().toString());
        TxContext context = new TxContext(txId, Instant.now(), PAYOUT, "Generated bounty reward",
                reward.bountyId().toString(), Map.copyOf(metadata));
        String funding = reward.metadata().getOrDefault("funding", "mint");
        boolean success = operations.submit(txId, () -> "treasury".equalsIgnoreCase(funding)
                ? DurablePayments.pay(txId, null, reward.playerId(), reward.currencyAmount(), context)
                : DurablePayments.mint(txId, reward.playerId(), reward.currencyAmount(), context));
        return success ? RewardProvider.PayoutResult.success(txId.toString())
                : RewardProvider.PayoutResult.failure("Economy rejected the bounty payout");
    }

    private EscrowProvider.Result transfer(UUID source, UUID target,
                                           BigDecimal amount, UUID txId, EconomyId cause, String description,
                                           String sourceId, Map<String, String> metadata) {
        if (amount == null || amount.signum() <= 0) return EscrowProvider.Result.failure("Amount must be positive");
        Map<String, String> values = new java.util.LinkedHashMap<>(metadata == null ? Map.of() : metadata);
        values.put("economy_bounties:operation_id", txId.toString());
        TxContext context = new TxContext(txId, Instant.now(), cause, description, sourceId, Map.copyOf(values));
        boolean success = operations.submit(txId, () -> DurablePayments.pay(txId, source, target, amount, context));
        return success ? EscrowProvider.Result.success(txId.toString())
                : EscrowProvider.Result.failure("Insufficient funds or Economy rejected the transfer");
    }

    private static UUID operationId(UUID bountyId, String operation) {
        return UUID.nameUUIDFromBytes(("economy_bounties:" + bountyId + ':' + operation).getBytes(StandardCharsets.UTF_8));
    }

    private record TxContext(UUID transactionId, Instant timestamp, EconomyId causeId, String description,
                             String source, Map<String, String> metadata) implements ITransactionContext {
        @Override public UUID getTransactionId() { return transactionId; }
        @Override public Instant getTimestamp() { return timestamp; }
        @Override public TransactionType getType() { return TransactionType.CUSTOM; }
        @Override public EconomyId getCauseId() { return causeId; }
        @Override public String getDescription() { return description; }
        @Override public String getSource() { return source; }
        @Override public Map<String, String> getMetadata() { return metadata; }
    }
}
