package com.hmdp;

import com.hmdp.service.impl.ShopServiceImpl;
import com.hmdp.utils.RedisWorker;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import javax.annotation.Resource;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@SpringBootTest
class HmDianPingApplicationTests {

    @Resource
    private ShopServiceImpl shopService;
    @Resource
    private RedisWorker worker;
    private ExecutorService es = Executors.newFixedThreadPool(50);
    @Test
    void testSaveShop(){
        shopService.saveShop2Redis(7L,10L);
    }
    @Test
    void testRedisWorker() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(30);
        Runnable task =()->{
            for (int i =0 ;i<10;i++){
                long id = worker.nextId("orders");
                System.out.println("id="+i+" "+id);
            }
        };
        long begin=System.currentTimeMillis();
        for (int i = 0; i < 30; i++) {
            es.submit(task);
        }
        latch.await();
        long end=System.currentTimeMillis();
        System.out.println(end-begin);
    }

}
