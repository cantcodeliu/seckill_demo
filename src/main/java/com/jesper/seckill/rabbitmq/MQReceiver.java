package com.jesper.seckill.rabbitmq;

import com.jesper.seckill.entity.User;
import com.jesper.seckill.service.SeckillService;
import com.jesper.seckill.util.BeanUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

/**
 * Created by jiangyunxiong on 2018/5/29.
 */
@Service
public class MQReceiver {

    private static Logger log = LoggerFactory.getLogger(MQReceiver.class);


    @Autowired
    SeckillService seckillService;

    @RabbitListener(queues=MQConfig.QUEUE)
    public void receive(String message){
        log.info("receive message:"+message);
        SeckillMessage m = BeanUtil.stringToBean(message, SeckillMessage.class);
        if (m == null || m.getUser() == null || m.getRequestId() == null) {
            return;
        }
        User user = m.getUser();
        long goodsId = m.getGoodsId();
        String requestId = m.getRequestId();

        //减库存 下订单 写入秒杀订单
        try {
            seckillService.seckill(user, goodsId, requestId);
        } catch (DuplicateKeyException e) {
            log.info("duplicate seckill message, requestId:{}", requestId);
        }
    }

    @RabbitListener(queues=MQConfig.ORDER_TIMEOUT_QUEUE)
    public void receiveOrderTimeout(String message){
        log.info("receive order timeout message:"+message);
        OrderTimeoutMessage m = BeanUtil.stringToBean(message, OrderTimeoutMessage.class);
        if (m == null || m.getOrderId() == null || m.getGoodsId() == null) {
            return;
        }

        seckillService.closeTimeoutOrder(m.getOrderId(), m.getGoodsId());
    }

    @RabbitListener(queues = MQConfig.TOPIC_QUEUE1)
    public void receiveTopic1(String message) {
        log.info(" topic  queue1 message:" + message);
    }

    @RabbitListener(queues = MQConfig.TOPIC_QUEUE2)
    public void receiveTopic2(String message) {
        log.info(" topic  queue2 message:" + message);
    }
}
