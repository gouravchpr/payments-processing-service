package com.cpt.payments.service.provider.handler;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import com.cpt.payments.constants.ErrorCodeEnum;
import com.cpt.payments.constants.TransactionStatusEnum;
import com.cpt.payments.dao.TransactionDao;
import com.cpt.payments.dto.Transaction;
import com.cpt.payments.exception.ValidationException;
import com.cpt.payments.http.HttpRequest;
import com.cpt.payments.http.HttpRestTemplateEngine;
import com.cpt.payments.pojo.PaymentResponse;
import com.cpt.payments.pojo.ProcessingServiceRequest;
import com.cpt.payments.pojo.provider.request.TrustlyProviderRequest;
import com.cpt.payments.pojo.provider.response.TrustlyProviderResponse;
import com.cpt.payments.service.PaymentStatusService;
import com.cpt.payments.service.ProviderHandler;
import com.cpt.payments.util.LogMessage;
import com.google.gson.Gson;

@Component
public class TrustlyProviderHandler implements ProviderHandler {

	private static final Logger LOGGER = LogManager.getLogger(TrustlyProviderHandler.class);

	@Value("${trustly.provider.service.process.payment}")
	private String processPaymentUrl;

	@Autowired
	private HttpRestTemplateEngine httpRestTemplateEngine;

	@Autowired
	private PaymentStatusService paymentStatusServiceImpl;

	@Autowired
	private TransactionDao transactionDaoImpl;

	@Override
	public PaymentResponse processPayment(Transaction transaction, ProcessingServiceRequest processingServiceRequest) {
		LogMessage.log(LOGGER, " processing trustly payment ");
		Gson gson = new Gson();

		TrustlyProviderRequest trustlyProviderRequest = TrustlyProviderRequest.builder().amount(transaction.getAmount())
				.creditorNumber(transaction.getCreditorAccount()).debitorNumber(transaction.getDebitorAccount())
				.currency(transaction.getCurrency()).transactionReference(transaction.getTxnReference())
				.firstName(processingServiceRequest.getFirstName()).lastName(processingServiceRequest.getLastName())
				.email(processingServiceRequest.getEmail()).build();

		LogMessage.log(LOGGER, " trustly provider request -> " + trustlyProviderRequest);

		HttpRequest httpRequest = HttpRequest.builder().httpMethod(HttpMethod.POST)
				.request(gson.toJson(trustlyProviderRequest)).url(processPaymentUrl).build();

		LogMessage.log(LOGGER, " updating transaction status to pending ");
		transaction.setTxnStatusId(TransactionStatusEnum.PENDING.getId());
		transaction = paymentStatusServiceImpl.updatePaymentStatus(transaction);

		ResponseEntity<String> response = httpRestTemplateEngine.execute(httpRequest);
		if (null == response || null == response.getBody() || 200 != response.getStatusCodeValue()) {
			LogMessage.log(LOGGER, " payment creation at provider failed -> " + response);
			throw new ValidationException(HttpStatus.INTERNAL_SERVER_ERROR,
					ErrorCodeEnum.FAILED_TO_CREATE_TRANSACTION.getErrorCode(),
					ErrorCodeEnum.FAILED_TO_CREATE_TRANSACTION.getErrorMessage());
		}

		TrustlyProviderResponse trustlyProviderResponse = gson.fromJson(response.getBody(),
				TrustlyProviderResponse.class);
		transaction.setProviderReference(trustlyProviderResponse.getPaymentId());
		transactionDaoImpl.updateProviderReference(transaction);

		PaymentResponse paymentResponse = PaymentResponse.builder().paymentReference(transaction.getTxnReference())
				.redirectUrl(trustlyProviderResponse.getRedirectUrl()).build();
		LogMessage.log(LOGGER, " payment response is -> " + paymentResponse);

		return paymentResponse;
	}

}
