package com.easychat.websocket.netty;

import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.*;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.http.HttpClientCodec;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;
import io.netty.handler.logging.LogLevel;
import io.netty.handler.logging.LoggingHandler;
import io.netty.handler.timeout.IdleStateHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import javax.annotation.Resource;
import java.util.concurrent.TimeUnit;

@ChannelHandler.Sharable
@Component("handlerWebSocket")
public class NettyWebSocketStarter extends SimpleChannelInboundHandler<TextWebSocketFrame> {
    private static final Logger logger = LoggerFactory.getLogger(NettyWebSocketStarter.class);
    @Resource
    private AppConfig appConfig;
    @Resource
    private HandlerWebSocket handlerWebSocket;
    private EventLoopGroup bossGroup = new NioEventLoopGroup(1);
    private EventLoopGroup workerGroup = new NioEventLoopGroup();
    //资源关闭 容器销毁时关闭
    @PreDestroy
    public void close(){
        bossGroup.shutdownGracefully();
        workerGroup.shutdownGracefully();
    }
    @Override
    public void run(){
        try{
            //创建服务端启动助手
            ServerBootstrap serverBootstrap = new ServerBootstrap();
            serverBootstrap.group(bossGroup,workerGroup);
            serverBootstrap.channel(NioServerSocketChannel.class)
                    .handler(new LoggingHandler(LogLevel.DEBUG))
                    .childHandler(new ChannelInitializer<Channel>(){
                       @Override
                        protected void initChannel(Channel channel){
                           ChannelPipeline pipeline = channel.pipeline();
                           //设置几个重要处理器
                           pipeline.addLast(new HttpClientCodec());
                           pipeline.addLast(new HttpObjectAggregator(64*1024));
                           pipeline.addLast(new IdleStateHandler(60,0,0, TimeUnit.SECONDS));
                           pipeline.addLast(new HandlerHeartBeat());
                           pipeline.addLast(new WebSocketServerProtocolHandler("/ws",null,true,64*1024,true,true,10000L));
                       }
                    });
            ChannelFuture channelFuture = serverBootstrap.bind(appConfig.getWsPost()).sync();
            logger.info("Netty WebSocket Server Started port:{}",appConfig.getWsPort());
            channelFuture.channel().closeFuture().sync();
        }catch(Exception e){
            e.printStackTrace();
            bossGroup.shutdownGracefully();
            workerGroup.shutdownGracefully();
        }finally{
            bossGroup.shutdownGracefully();
            workerGroup.shutdownGracefully();
        }
    }
}
