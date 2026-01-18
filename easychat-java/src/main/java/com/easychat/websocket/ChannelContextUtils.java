package com.easychat.websocket;

import com.alibaba.fastjson.JSON;
import com.easychat.entity.constants.Constants;
import com.easychat.entity.dto.MessageSendDto;
import com.easychat.entity.dto.WsInitData;
import com.easychat.entity.enums.MessageTypeEnum;
import com.easychat.entity.enums.UserContactApplyStatusEnum;
import com.easychat.entity.enums.UserContactTypeEnum;
import com.easychat.entity.po.*;
import com.easychat.entity.query.*;
import com.easychat.mappers.*;
import com.easychat.redis.RedisComponent;
import com.easychat.utils.JsonUtils;
import com.easychat.utils.StringTools;
import io.netty.channel.Channel;
import io.netty.channel.group.ChannelGroup;
import io.netty.channel.group.DefaultChannelGroup;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.util.Attribute;
import io.netty.util.AttributeKey;
import io.netty.util.concurrent.GlobalEventExecutor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.annotation.Resource;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.stream.Collectors;

public class ChannelContextUtils {
    private static final Logger logger = LoggerFactory.getLogger(ChannelContextUtils.class);
    @Resource
    private RedisComponent redisComponent;
    public static final ConcurrentMap<String, Channel> USER_CONTEXT_MAP = new ConcurrentHashMap();
    public static final ConcurrentMap<String, ChannelGroup> GROUP_CONTEXT_MAP = new ConcurrentHashMap();
    @Resource
    private UserInfoMapper<UserInfo, UserInfoQuery> userInfoMapper;
    @Resource
    private ChatSessionUserMapper<ChatSessionUser,ChatSessionUserQuery> chatSessionUserMapper;
    @Resource
    private UserContactMapper<UserContact,UserContactQuery> userContactMapper;
    @Resource
    private ChatMessageMapper<ChatMessage,ChatMessageQuery> chatMessageMapper;
    @Resource
    private UserContactApplyMapper<UserContactApply,UserContactApplyQuery> userContactApplyMapper;
    public void addContext(String userId,Channel channel){
       try{
           String channelId = channel.id().toString();
           AttributeKey attributeKey = null;
           if(!AttributeKey.exists(channelId)){
               attributeKey = AttributeKey.newInstance(channel.id().toString());
           }else{
               attributeKey = AttributeKey.valueOf(channel.id().toString());
           }
           channel.attr(attributeKey).set(userId);
           List<String> contactList = redisComponent.getUserContactList(userId);
           for(String groupId :contactList){
               if(groupId.startsWith(UserContactTypeEnum.GROUP.getPrefix())){
                   add2Group(groupId,channel);
               }
           }
           USER_CONTEXT_MAP.put(userId,channel);
           redisComponent.saveUserHeartBeat(userId);

           //更新用户最后链接时间
           UserInfo updateInfo = new UserInfo();
           updateInfo.setLastLoginTime(new Date());
           userInfoMapper.updateByUserId(updateInfo,userId);

           //给用户发送一些消息
           //获取最后离线时间
           UserInfo userInfo = userInfoMapper.selectByUserId(userId);
           Long sourceLastOffTime = userInfo.getLastOffTime();
           //这里避免时间差
           Long lastOffTime = sourceLastOffTime;
           if(sourceLastOffTime !=null &&System.currentTimeMillis() - Constants.MILLISECOND_3DAYS_AGO>sourceLastOffTime){
               lastOffTime = Constants.MILLISECOND_3DAYS_AGO;
           }
           //查询会话信息查询所有会话避免换设备会话不同步
           ChatSessionUserQuery sessionUserQuery = new ChatSessionUserQuery();
           sessionUserQuery.setUserId(userId);
           sessionUserQuery.setOrderBy("last_receive_time DESC");
           List<ChatSessionUser> chatSessionList = chatSessionUserMapper.selectList(sessionUserQuery);
           WsInitData wsInitData = new WsInitData();
           wsInitData.setChatSessionList(chatSessionList);
           //查询聊天消息
           //查询联系人
           UserContactQuery contactQuery = new UserContactQuery();
           contactQuery.setContactType(UserContactTypeEnum.GROUP.getType());
           contactQuery.setUserId(userId);
           List<UserContact> groupContactList = userContactMapper.selectList(contactQuery);
           List<String> groupIdList = groupContactList.stream().map(item->item.getContactId()).collect(Collectors.toList());
           //自己也加进去
           groupIdList.add(userId);

           ChatMessageQuery messageQuery = new ChatMessageQuery();
           messageQuery.setContactIdList(groupIdList);
           messageQuery.setLastReceiveTime(lastOffTime);
           List<ChatMessage> chatMessageList = chatMessageMapper.selectList(messageQuery);
           wsInitData.setChatMessageList(chatMessageList);
           //查询好友申请
           UserContactApplyQuery applyQuery = new UserContactApplyQuery();
           applyQuery.setReceiveUserId(userId);
           applyQuery.setLastApplyTimestamp(sourceLastOffTime);
           applyQuery.setStatus(UserContactApplyStatusEnum.INIT.getStatus());
           Integer applyCount = userContactApplyMapper.selectCount(applyQuery);
           wsInitData.setApplyCount(applyCount);

           //发消息
           MessageSendDto messageSendDto = new MessageSendDto();
           messageSendDto.setMessageType(MessageTypeEnum.INIT.getType());
           messageSendDto.setContactId(userId);
           messageSendDto.setExtendData(wsInitData);

           sendMsg(messageSendDto,userId);
       }catch(Exception e){
           logger.error("初始化失败",e);
       }
    }
    //删除通道链接异常
    public void removeContext(Channel channel){
        Attribute<String> attribute = channel.attr(AttributeKey.valueOf(channel.id().toString()));
        String userId = attribute.get();
        if(!StringTools.isEmpty(userId)){
            USER_CONTEXT_MAP.remove(userId);
        }
        redisComponent.removeUserHeartBeat(userId);
        //更新最后断线时间
        UserInfo userInfo = new UserInfo();
        userInfo.setLastOffTime(System.currentTimeMillis());
        userInfoMapper.updateByUserId(userInfo,userId);
    }
    public void closeContext(String userId){
        if(StringTools.isEmpty(userId)){
            return;
        }
        redisComponent.cleanUserTokenByUserId(userId);
        Channel channel = USER_CONTEXT_MAP.get(userId);
        USER_CONTEXT_MAP.remove(userId);
        if(channel!=null){
            channel.close();
        }
    }
    public void sendMessage(MessageSendDto messageSendDto){
        UserContactTypeEnum contactTypeEnum = UserContactTypeEnum.getByPrefix(messageSendDto.getContactId());
        switch(contactTypeEnum){
            case USER:
                send2User(messageSendDto);
                break;
            case GROUP:
                sendMsg2Group(messageSendDto);
        }
    }
    //发消息给用户
    private void send2User(MessageSendDto messageSendDto){
        String contactId = messageSendDto.getContactId();
        sendMsg(messageSendDto,contactId);
        if(MessageTypeEnum.FORCE_OFF_LINE.getType().equals(messageSendDto.getMessageType())){
            closeContext(contactId);
        }
    }
    //发消息到组
    private void sendMsg2Group(MessageSendDto messageSendDto){
        if(messageSendDto.getContactId()==null){
            return;
        }
        ChannelGroup group = GROUP_CONTEXT_MAP.get(messageSendDto.getContactId());
        if(group==null){
            return;
        }
        group.writeAndFlush(new TextWebSocketFrame(JSON.toJSONString(messageSendDto)));
        //移除群聊
        MessageTypeEnum messageTypeEnum = MessageTypeEnum.getByType(messageSendDto.getMessageType());
        if(MessageTypeEnum.LEAVE_GROUP==messageTypeEnum||MessageTypeEnum.REMOVE_GROUP==messageTypeEnum){
            String userId = (String) messageSendDto.getExtendData();
            redisComponent.removeUserContact(userId,messageSendDto.getContactId());
            Channel channel = USER_CONTEXT_MAP.get(userId);
            if(channel==null){
                return;
            }
            group.remove(channel);
        }
        if(MessageTypeEnum.DISSOLUTION_GROUP==messageTypeEnum){
            GROUP_CONTEXT_MAP.remove(messageSendDto.getContactId());
            group.close();
        }
    }
    private static void sendMsg(MessageSendDto messageSendDto,String receiveId){
        if(receiveId==null){
            return;
        }
        Channel sendChannel = USER_CONTEXT_MAP.get(receiveId);
        if(sendChannel==null){
            return;
        }
        if(MessageTypeEnum.ADD_FRIEND_SELF.getType().equals(messageSendDto.getMessageType())){
            UserInfo userInfo = (UserInfo) messageSendDto.getExtendData();
            messageSendDto.setMessageType(MessageTypeEnum.ADD_FRIEND.getType());
            messageSendDto.setContactId(userInfo.getUserId());
            messageSendDto.setContactName(userInfo.getNickName());
            messageSendDto.setExtendData(null);
        }else{
            messageSendDto.setContactId(messageSendDto.getSendUserId());
            messageSendDto.setContactName(messageSendDto.getSendUserNickName());

        }
        /*
        * messageSendDto 是“发给对方客户端的消息对象”，
          而 contactId 表示的是——
      「对方客户端眼里，这条消息的聊天对象是谁」。

         所以：

       当消息到了对方手上时，
       对方看到的 contactId，就是你（发送者）。*/
        sendChannel.writeAndFlush(new TextWebSocketFrame(JsonUtils.convertObj2Json(messageSendDto)));
    }

    private void add2Group(String groupId,Channel context){
        ChannelGroup group = GROUP_CONTEXT_MAP.get(groupId);
        if(group == null){
            group = new DefaultChannelGroup(GlobalEventExecutor.INSTANCE);
            GROUP_CONTEXT_MAP.put(groupId,group);
        }
        if(context==null){
            return;
        }
        group.add(context);
    }
    /*
    并发场景下会发生什么？

    两个线程同时进入：

     都 get == null

     都 new 了一个 ChannelGroup

     后一个 put 覆盖前一个

     前一个 group 里的 Channel 可能丢失

     ChannelGroup group = GROUP_CONTEXT_MAP.computeIfAbsent(
        groupId,
        k -> new DefaultChannelGroup(GlobalEventExecutor.INSTANCE)
     );

     if (context != null) {
        group.add(context);
     }

     */


    public void addUser2Group(String userId,String groupId){
        Channel channel = USER_CONTEXT_MAP.get(userId);
        add2Group(groupId,channel);
    }
    /*每次用户登录 / 建立连接，都会创建一个新的 Channel；
      Channel 不能复用。*/

    //Map<String, ChannelGroup> USER_CHANNELS_MAP;多端接入
    /*public void addUser2Group(String userId, String groupId) {
        ChannelGroup userChannels = USER_CHANNEL_MAP.get(userId);
        if (userChannels == null) {
           return;
        }
        add2Group(groupId, userChannels);
    }*/
}
