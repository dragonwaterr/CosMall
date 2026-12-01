package Midas.cosmeticshop.payment;

import com.siot.IamportRestClient.IamportClient;
import com.siot.IamportRestClient.exception.IamportResponseException;
import com.siot.IamportRestClient.response.IamportResponse;
import com.siot.IamportRestClient.response.Payment;
import org.springframework.stereotype.Component;

import java.io.IOException;

/* Iamport REST API로 결제를 조회하는 구현 */
@Component
public class IamportPaymentGatewayClient implements PaymentGatewayClient {

    private final IamportClient iamportClient;

    public IamportPaymentGatewayClient(IamportClient iamportClient) {
        this.iamportClient = iamportClient;
    }

    @Override
    public PgPayment getPayment(String impUid) {
        try {
            IamportResponse<Payment> response = iamportClient.paymentByImpUid(impUid);
            Payment payment = response.getResponse();
            if (payment == null) {
                throw new PaymentGatewayException("PG 결제 정보가 없습니다: " + response.getMessage(), null);
            }
            return new PgPayment(payment.getImpUid(), payment.getMerchantUid(), payment.getAmount(), payment.getStatus());
        } catch (IamportResponseException | IOException e) {
            throw new PaymentGatewayException("PG 결제 조회 실패: " + e.getMessage(), e);
        }
    }
}
