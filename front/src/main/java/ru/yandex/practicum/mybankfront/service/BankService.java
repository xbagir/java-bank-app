package ru.yandex.practicum.mybankfront.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import ru.yandex.practicum.mybankfront.client.AccountClient;
import ru.yandex.practicum.mybankfront.client.CashClient;
import ru.yandex.practicum.mybankfront.client.TransferClient;
import ru.yandex.practicum.mybankfront.controller.dto.AccountDto;
import ru.yandex.practicum.mybankfront.controller.dto.AccountResponse;
import ru.yandex.practicum.mybankfront.controller.dto.CashAction;
import ru.yandex.practicum.mybankfront.controller.dto.CashResponse;
import ru.yandex.practicum.mybankfront.controller.dto.TransferResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
public class BankService {

    private static final Logger log = LoggerFactory.getLogger(BankService.class);

    private final AccountClient accountClient;
    private final CashClient cashClient;
    private final TransferClient transferClient;

    public BankService(AccountClient accountClient,
                       CashClient cashClient,
                       TransferClient transferClient) {
        this.accountClient = accountClient;
        this.cashClient = cashClient;
        this.transferClient = transferClient;
    }

    public AccountResponse getAccount() {
        log.debug("Front account data requested");
        try {
            return accountClient.getCurrentAccount();
        } catch (RuntimeException exception) {
            log.error("Front account data request failed", exception);
            throw exception;
        }
    }

    public List<AccountDto> getOtherAccounts() {
        log.debug("Front recipients requested");
        try {
            return accountClient.getOtherAccounts();
        } catch (RuntimeException exception) {
            log.error("Front recipients request failed", exception);
            throw exception;
        }
    }

    public AccountResponse updateAccount(String name, LocalDate birthdate) {
        log.info("Front profile update requested");
        try {
            return accountClient.updateCurrentAccount(name, birthdate);
        } catch (RuntimeException exception) {
            log.error("Front profile update failed", exception);
            throw exception;
        }
    }

    public CashResponse cash(BigDecimal value, CashAction action, UUID requestId) {
        log.info("Front cash operation requested: action={}, amount={}, requestId={}",
                action, value, requestId);
        try {
            return action == CashAction.PUT
                    ? cashClient.deposit(value, requestId)
                    : cashClient.withdraw(value, requestId);
        } catch (RuntimeException exception) {
            log.error("Front cash operation failed: action={}, requestId={}", action, requestId,
                    exception);
            throw exception;
        }
    }

    public TransferResponse transfer(String login, BigDecimal value, UUID requestId) {
        log.info("Front transfer requested: recipient={}, amount={}, requestId={}",
                login, value, requestId);
        try {
            return transferClient.transfer(login, value, requestId);
        } catch (RuntimeException exception) {
            log.error("Front transfer failed: recipient={}, requestId={}", login, requestId,
                    exception);
            throw exception;
        }
    }
}
