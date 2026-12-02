// src/components/payment/EasyPayment.jsx
import React from 'react';
import { userAPI } from '../../utils/customAxios';

const EasyPayment = ({ orderId, merchantUid, amount, orderName, buyerInfo, onSuccess, onFail }) => {
    const onClickPayment = () => {
        if (!window.IMP) {
            alert('결제 모듈을 불러오는데 실패했습니다.');
            return;
        }

        // 필수 값 검증
        if (!orderId) {
            alert('주문 정보가 없습니다.');
            return;
        }

        if (!amount || amount <= 0) {
            alert('결제 금액이 올바르지 않습니다.');
            return;
        }

        if (!buyerInfo || !buyerInfo.name || !buyerInfo.email) {
            alert('구매자 정보가 부족합니다.');
            return;
        }

        const { IMP } = window;
        IMP.init('imp86215134');

        const paymentData = {
            pg: 'kakaopay.TC0ONETIME',
            pay_method: 'card',
            merchant_uid: merchantUid, // 서버가 발급한 주문 번호 (결제 확정 때 서버가 PG 결제와 대조)
            name: orderName || '상품 결제',
            amount: amount,
            buyer_email: buyerInfo.email,
            buyer_name: buyerInfo.name,
            buyer_addr: buyerInfo.addr || '',
            digital: false,
            app_scheme: 'cosmetic-shop',
            currency: 'KRW'
        };

        IMP.request_pay(
            paymentData,
            async function (rsp) {
                if (rsp.success) {
                    try {
                        // 결제 확정: 금액과 상태는 서버가 PG 조회 결과로 확인한다
                        const response = await userAPI.payment.processKakaoPay({
                            impUid: rsp.imp_uid,
                            orderId: orderId
                        });

                        if (response.data && response.data.success) {
                            alert('결제가 완료되었습니다.');
                            if (onSuccess) onSuccess(response.data);
                        } else {
                            throw new Error(response.data?.error || '결제 처리 실패');
                        }
                    } catch (error) {
                        console.error('결제 처리 중 오류 발생:', error);
                        alert(`결제 처리 중 오류가 발생했습니다: ${error.message}`);
                        if (onFail) onFail(error);
                    }
                } else {
                    console.error('결제 실패:', rsp);
                    alert(`결제 실패: ${rsp.error_msg}`);
                    if (onFail) onFail(rsp);
                }
            }
        );
    };

    return (
        <button 
            className="w-full py-3 bg-yellow-500 hover:bg-yellow-600 text-white font-semibold rounded-lg transition-colors"
            onClick={onClickPayment}
        >
            카카오페이로 결제하기
        </button>
    );
};

export default EasyPayment;