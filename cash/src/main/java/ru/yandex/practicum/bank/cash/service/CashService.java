package ru.yandex.practicum.bank.cash.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import ru.yandex.practicum.bank.cash.client.AccountsClient;
import ru.yandex.practicum.bank.cash.dto.AccountResponse;
import ru.yandex.practicum.bank.cash.dto.CashResponse;
import ru.yandex.practicum.bank.cash.exception.InsufficientFundsException;
import ru.yandex.practicum.bank.cash.exception.InvalidCashOperationException;
import ru.yandex.practicum.bank.cash.metrics.CashMetrics;
import ru.yandex.practicum.bank.cash.model.CashOperation;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

@Service
public class CashService {

    private static final Logger log = LoggerFactory.getLogger(CashService.class);

    private final AccountsClient accountsClient;
    private final CashOperationStore operationStore;
    private final CashMetrics cashMetrics;

    public CashService(AccountsClient accountsClient, CashOperationStore operationStore,
                       CashMetrics cashMetrics) {
        this.accountsClient = accountsClient;
        this.operationStore = operationStore;
        this.cashMetrics = cashMetrics;
    }

    public CashResponse deposit(String login, BigDecimal amount, UUID requestId) {
        log.debug("Cash deposit requested: login={}, amount={}, requestId={}",
                login, amount, requestId);
        try {
            CashResponse response = execute(login, amount, requestId, CashOperation.Type.DEPOSIT);
            log.info("Cash deposit completed: login={}, amount={}, requestId={}, balance={}",
                    login, amount, requestId, response.balance());
            return response;
        } catch (RuntimeException exception) {
            log.warn("Cash deposit failed: login={}, amount={}, requestId={}, reason={}",
                    login, amount, requestId, exception.getMessage());
            throw exception;
        }
    }

    public CashResponse withdraw(String login, BigDecimal amount, UUID requestId) {
        log.debug("Cash withdrawal requested: login={}, amount={}, requestId={}",
                login, amount, requestId);
        try {
            CashResponse response = execute(login, amount, requestId, CashOperation.Type.WITHDRAW);
            log.info("Cash withdrawal completed: login={}, amount={}, requestId={}, balance={}",
                    login, amount, requestId, response.balance());
            return response;
        } catch (RuntimeException exception) {
            cashMetrics.recordWithdrawFailure(login);
            log.warn("Cash withdrawal failed: login={}, amount={}, requestId={}, reason={}",
                    login, amount, requestId, exception.getMessage());
            throw exception;
        }
    }

    private CashResponse execute(String login, BigDecimal amount, UUID requestId,
                                 CashOperation.Type type) {
        validateAmount(amount, requestId);

        CashOperation operation;
        try {
            operation = operationStore.createPending(requestId, login, type, amount);
        } catch (DataIntegrityViolationException exception) {
            operation = operationStore.find(requestId)
                    .orElseThrow(() -> new InvalidCashOperationException(
                            "Операция уже выполняется"));
        }

        if (operation.getStatus() == CashOperation.Status.SUCCESS) {
            return operationStore.toResponse(operation);
        }
        if (operation.getStatus() == CashOperation.Status.FAILED) {
            throw new InvalidCashOperationException(operation.getFailureReason());
        }

        try {
            AccountResponse account = type == CashOperation.Type.DEPOSIT
                    ? accountsClient.deposit(login, amount, requestId)
                    : accountsClient.withdraw(login, amount, requestId);
            return operationStore.toResponse(
                    operationStore.markSuccess(requestId, account.balance()));
        } catch (InsufficientFundsException | InvalidCashOperationException exception) {
            CashOperation failed = operationStore.markFailed(requestId, exception.getMessage());
            if (failed.getStatus() == CashOperation.Status.SUCCESS) {
                return operationStore.toResponse(failed);
            }
            throw exception;
        }
    }

    private void validateAmount(BigDecimal amount, UUID requestId) {
        if (requestId == null) {
            throw new InvalidCashOperationException("Идентификатор операции обязателен");
        }
        if (amount == null || amount.signum() <= 0) {
            throw new InvalidCashOperationException("Сумма должна быть больше нуля");
        }
        try {
            amount.setScale(2, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new InvalidCashOperationException(
                    "Сумма должна содержать не более 2 знаков после запятой");
        }
        if (amount.precision() - amount.scale() > 17) {
            throw new InvalidCashOperationException("Сумма слишком велика");
        }
    }
}
