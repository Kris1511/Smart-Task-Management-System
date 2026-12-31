package com.taskflow.auth.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.taskflow.auth.dto.AuthDtos.TwoFactorChallenge;
import com.taskflow.auth.entity.TwoFactorCode;
import com.taskflow.auth.entity.TwoFactorCode.Purpose;
import com.taskflow.auth.entity.User;
import com.taskflow.auth.repository.TwoFactorCodeRepository;
import com.taskflow.auth.repository.UserRepository;
import com.taskflow.auth.security.AuthSecurityProperties;
import com.taskflow.auth.service.AuthErrors.CodeExpiredException;
import com.taskflow.common.error.ApiException;
import com.taskflow.common.error.Exceptions.TooManyRequestsException;
import com.taskflow.notification.api.AccountEmail;
import com.taskflow.notification.api.AccountEmail.Kind;

/**
 * Codes sent by email. Who asks for one gets a random value, the challenge, and must show both. The database has only hashes,
 * and the code's hash includes the challenge: a copy of the database is no help in finding the code.
 *
 * <p>Guessing is limited per challenge, by the number of codes per hour and, when signing in, by the limit for failed
 * sign-ins. The emails are sent after the transaction, see {@link #send}.
 */
@Service
public class TwoFactorService {

	private static final Logger log = LoggerFactory.getLogger(TwoFactorService.class);
	private static final Duration HOUR = Duration.ofHours(1);

	private final TwoFactorCodeRepository codes;
	private final UserRepository users;
	private final AuthSecurityProperties.TwoFactor settings;
	private final AccountMailer mailer;
	private final Clock clock;

	public TwoFactorService(TwoFactorCodeRepository codes, UserRepository users, AuthSecurityProperties properties,
			AccountMailer mailer, Clock clock) {
		this.codes = codes;
		this.users = users;
		this.settings = properties.twoFactor();
		this.mailer = mailer;
		this.clock = clock;
	}

	/** A code that is stored but not sent yet. */
	public record NewCode(AccountEmail email, TwoFactorChallenge challenge) {

		@Override
		public String toString() {
			return "NewCode[" + email + "]";
		}
	}

	/**
	 * {@code noRollbackFor}: whether a refusal undoes the rest is for the caller to say.
	 *
	 * @param signInId the attempt in the sign-in history; null for {@link Purpose#ENABLE}
	 */
	@Transactional(propagation = Propagation.MANDATORY, noRollbackFor = ApiException.class)
	public NewCode create(User user, Purpose purpose, Long signInId) {
		Instant now = Instant.now(clock);
		checkCodesPerHour(user, now);
		String challenge = Secrets.randomToken();
		return issue(new TwoFactorCode(user.getId(), purpose, Secrets.sha256(challenge), signInId, now), challenge, user, now);
	}

	/** Another code instead of the last one. */
	@Transactional
	public NewCode repeat(String challenge, Purpose purpose) {
		TwoFactorCode waiting = waiting(challenge, purpose);
		User user = users.findById(waiting.getUserId()).filter(User::isActive).orElseThrow(() -> expired(purpose));
		Instant now = Instant.now(clock);
		long wait = Duration.between(now, waiting.getSentAt().plus(settings.resendAfter())).toSeconds() + 1;
		if (wait > 1) {
			throw new TooManyRequestsException("A code was sent a moment ago. Please wait a little for the next one.", wait);
		}
		if (resendsLeft(waiting) <= 0) {
			throw new CodeExpiredException("No more codes can be sent for this attempt. " + startAgain(purpose));
		}
		checkCodesPerHour(user, now);
		return issue(waiting, challenge, user, now);
	}

	/** Call it after the transaction. If it fails, the person must hear of it: no code will come. */
	public TwoFactorChallenge send(NewCode code) {
		mailer.send(code.email());
		return code.challenge();
	}

	/** The code that is waited for, locked. @throws CodeExpiredException if there is none (any more) */
	@Transactional(propagation = Propagation.MANDATORY, noRollbackFor = ApiException.class)
	public TwoFactorCode waiting(String challenge, Purpose purpose) {
		return codes.findByChallengeForUpdate(Secrets.sha256(challenge))
				.filter(c -> c.getPurpose() == purpose && !c.isExpired(Instant.now(clock)) && c.getWrongAttempts() < settings.maxAttempts())
				.orElseThrow(() -> expired(purpose));
	}

	/** True: the code is right, and used up. False: one attempt less. */
	@Transactional(propagation = Propagation.MANDATORY)
	public boolean accept(TwoFactorCode waiting, String challenge, String code) {
		if (Secrets.same(hash(challenge, code), waiting.getCodeHash())) {
			codes.delete(waiting);
			return true;
		}
		waiting.countWrongAttempt();
		return false;
	}

	/** What to answer after a wrong code. */
	public RuntimeException rejection(TwoFactorCode waiting) {
		return waiting.getWrongAttempts() < settings.maxAttempts() ? new AuthErrors.WrongCodeException()
				: new CodeExpiredException("The code was wrong too often. " + startAgain(waiting.getPurpose()));
	}

	/** For changes that make waiting codes worthless, such as a new password. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void discardAll(long userId) {
		codes.deleteForUser(userId);
	}

	static CodeExpiredException expired(Purpose purpose) {
		return new CodeExpiredException("This code is not valid any more. " + startAgain(purpose));
	}

	private static String startAgain(Purpose purpose) {
		return purpose == Purpose.SIGN_IN ? "Please sign in again." : "Please start again.";
	}

	private NewCode issue(TwoFactorCode row, String challenge, User user, Instant now) {
		String code = Secrets.randomCode();
		Instant expiry = now.plus(settings.codeTtl());
		row.sent(hash(challenge, code), now, expiry);
		codes.save(row);
		Kind kind = row.getPurpose() == Purpose.SIGN_IN ? Kind.SIGN_IN_CODE : Kind.TWO_FACTOR_CODE;
		return new NewCode(new AccountEmail(kind, user.getId(), user.getEmail(), user.getFullName(), code, expiry),
				new TwoFactorChallenge(challenge, settings.codeTtl().toSeconds(), settings.resendAfter().toSeconds(), resendsLeft(row)));
	}

	private int resendsLeft(TwoFactorCode row) {
		return Math.max(0, settings.maxResends() + 1 - row.getTimesSent());
	}

	/** Somebody who knows a password must not be able to flood the owner's mailbox, or to guess on and on. */
	private void checkCodesPerHour(User user, Instant now) {
		List<TwoFactorCode> recent = codes.findByUserIdAndCreatedAtAfterOrderByCreatedAt(user.getId(), now.minus(HOUR));
		if (recent.stream().mapToInt(TwoFactorCode::getTimesSent).sum() >= settings.maxCodesPerHour()) {
			log.warn("User {} was sent {} codes within an hour; no more for now", user.getId(), settings.maxCodesPerHour());
			long wait = Duration.between(now, recent.get(0).getCreatedAt().plus(HOUR)).toSeconds() + 1;
			throw new TooManyRequestsException("Too many codes were requested. Please try again later.", wait);
		}
	}

	private static String hash(String challenge, String code) {
		return Secrets.sha256(challenge + ":" + code);
	}
}
