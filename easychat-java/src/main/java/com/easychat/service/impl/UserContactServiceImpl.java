package com.easychat.service.impl;

import com.easychat.entity.dto.MessageSendDto;
import com.easychat.entity.dto.SysSettingDto;
import com.easychat.entity.dto.UserContactSearchResultDto;
import com.easychat.entity.enums.*;
import com.easychat.entity.po.*;
import com.easychat.entity.query.*;
import com.easychat.exception.BusinessException;
import com.easychat.mappers.*;
import com.easychat.redis.RedisComponent;
import com.easychat.service.UserContactService;
import com.easychat.utils.CopyTools;
import com.easychat.utils.StringTools;
import com.easychat.vo.PaginationResultVO;
import com.easychat.websocket.ChannelContextUtils;
import com.easychat.websocket.MessageHandler;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

@Service("userContactService")
public class UserContactServiceImpl implements UserContactService {
    @Resource
    private UserContactMapper<UserContact, UserContactQuery> userContactMapper;

    @Resource
    private GroupInfoMapper<GroupInfo, GroupInfoQuery> groupInfoMapper;

    @Resource
    private UserInfoMapper<UserInfo, UserInfoQuery> userInfoMapper;

    @Resource
    private RedisComponent redisComponent;

    @Resource
    private ChatSessionMapper<ChatSession, ChatSessionQuery> chatSessionMapper;

    @Resource
    private ChatSessionUserMapper<ChatSessionUser, ChatSessionUserQuery> chatSessionUserMapper;

    @Resource
    private ChatMessageMapper<ChatMessage, ChatMessageQuery> chatMessageMapper;

    @Resource
    private MessageHandler messageHandler;

    @Resource
    private ChannelContextUtils channelContextUtils;
    /**
     * 根据条件查询列表
     */
    @Override
    public List<UserContact> findListByParam(UserContactQuery param) {
        return this.userContactMapper.selectList(param);
    }

    /**
     * 根据条件查询列表
     */
    @Override
    public Integer findCountByParam(UserContactQuery param) {
        return this.userContactMapper.selectCount(param);
    }

    /**
     * 分页查询方法
     */
    @Override
    public PaginationResultVO<UserContact> findListByPage(UserContactQuery param){
        int count = this.findCountByParam(param);
        int pageSize = param.getPageSize()==null?15:param.getPageSize();

        SimplePage page = new SimplePage(param.getPageNo(),count,pageSize);
        param.setSimplePage(page);
        List<UserContact> list = this.findListByParam(param);
        PaginationResultVO<UserContact> result = new PaginationResultVO<>(count,page.getPageSize(),page.getPageNo(),page.getPageTotal(),list);
        return result;
    }
    /**
     * 新增
     */
    @Override
    public Integer add(UserContact bean) {
        return this.userContactMapper.insert(bean);
    }

    /**
     * 批量新增
     */
    @Override
    public Integer addBatch(List<UserContact> listBean) {
        if (listBean == null || listBean.isEmpty()) {
            return 0;
        }
        return this.userContactMapper.insertBatch(listBean);
    }

    /**
     * 批量新增或者修改
     */
    @Override
    public Integer addOrUpdateBatch(List<UserContact> listBean) {
        if (listBean == null || listBean.isEmpty()) {
            return 0;
        }
        return this.userContactMapper.insertOrUpdateBatch(listBean);
    }

    /**
     * 多条件更新
     */
    @Override
    public Integer updateByParam(UserContact bean, UserContactQuery param) {
        StringTools.checkParam(param);
        return this.userContactMapper.updateByParam(bean, param);
    }

    /**
     * 多条件删除
     */
    @Override
    public Integer deleteByParam(UserContactQuery param) {
        StringTools.checkParam(param);
        return this.userContactMapper.deleteByParam(param);
    }

    /**
     * 根据UserIdAndContactId获取对象
     */
    @Override
    public UserContact getUserContactByUserIdAndContactId(String userId, String contactId) {
        return this.userContactMapper.selectByUserIdAndContactId(userId, contactId);
    }

    /**
     * 根据UserIdAndContactId修改
     */
    @Override
    public Integer updateUserContactByUserIdAndContactId(UserContact bean, String userId, String contactId) {
        return this.userContactMapper.updateByUserIdAndContactId(bean, userId, contactId);
    }

    /**
     * 根据UserIdAndContactId删除
     */
    @Override
    public Integer deleteUserContactByUserIdAndContactId(String userId, String contactId) {
        return this.userContactMapper.deleteByUserIdAndContactId(userId, contactId);
    }

    @Override
    public UserContactSearchResultDto searchContact(String userId,String contactId){
        UserContactTypeEnum typeEnum = UserContactTypeEnum.getByPrefix(contactId);
        if(typeEnum == null){
            return null;
        }
        UserContactSearchResultDto resultDto = new UserContactSearchResultDto();
        switch (typeEnum){
            case USER:
                UserInfo userInfo = userInfoMapper.selectByUserId(contactId);
                if(userInfo == null){
                    return null;
                }
                resultDto = CopyTools.copy(userInfo,UserContactSearchResultDto.class);
                break;
            case GROUP:
                GroupInfo groupInfo = groupInfoMapper.selectByGroupId(contactId);
                if(groupInfo == null){
                    return null;
                }
                resultDto.setNickName(groupInfo.getGroupName());
                break;
        }
        resultDto.setContactId(contactId);
        resultDto.setContactType(typeEnum.toString());

        if(userId.equals(contactId)){
            resultDto.setStatus(UserContactStatusEnum.FRIEND.getStatus());
            return resultDto;
        }
        //查询是否已经是好友
        UserContact userContact = this.userContactMapper.selectByUserIdAndContactId(userId,contactId);
        resultDto.setStatus(userContact==null?null:userContact.getStatus());
        return resultDto;

    }
    @Override
    public void addContact(String applyUserId, String receiveUserId, String contactId, Integer contactType,String applyInfo){
        if(UserContactTypeEnum.GROUP.getType().equals(contactType)){
            UserContactQuery contactQuery = new UserContactQuery();
            contactQuery.setContactId(contactId);
            contactQuery.setStatus(UserContactStatusEnum.FRIEND.getStatus());
            Integer count = userContactMapper.selectCount(contactQuery);
            SysSettingDto sysSettingDto = redisComponent.getSysSetting();
            if(count >= sysSettingDto.getMaxGroupMemberCount()){
                throw new BusinessException("成员已满，无法加入");
            }
        }
        Date curDate = new Date();
        List<UserContact> contactList = new ArrayList<>();
        UserContact userContact = new UserContact();
        userContact.setUserId(applyUserId);
        userContact.setContactId(contactId);
        userContact.setContactType(contactType);
        userContact.setCreateTime(curDate);
        userContact.setLastUpdateTime(curDate);
        userContact.setStatus(UserContactStatusEnum.FRIEND.getStatus());
        contactList.add(userContact);

        if(UserContactTypeEnum.USER.getType().equals(contactType)){
            userContact = new UserContact();
            userContact.setUserId(receiveUserId);
            userContact.setContactId(applyUserId);
            userContact.setContactType(contactType);
            userContact.setCreateTime(curDate);
            userContact.setLastUpdateTime(curDate);
            userContact.setStatus(UserContactStatusEnum.FRIEND.getStatus());
            contactList.add(userContact);
        }

        userContactMapper.insertOrUpdateBatch(contactList);

        if(UserContactTypeEnum.USER.getType().equals(contactType)){
            redisComponent.addUserContact(receiveUserId,applyUserId);
        }

        redisComponent.addUserContact(applyUserId,contactId);

        String sessionId = null;
        if(UserContactTypeEnum.USER.getType().equals(contactType)){
            sessionId = StringTools.getChatSessionId4User(new String[]{applyUserId,contactId});
        }else{
            sessionId = StringTools.getChatSessionId4Group(contactId);
        }

        List<ChatSessionUser> chatSessionUserList = new ArrayList<>();
        if(UserContactTypeEnum.USER.getType().equals(contactType)){
            ChatSession chatSession = new ChatSession();
            chatSession.setSessionId(sessionId);
            chatSession.setLastReceiveTime(curDate.getTime());
            chatSession.setLastMessage(applyInfo);
            this.chatSessionMapper.insertOrUpdate(chatSession);

            ChatSessionUser applySessionUser = new ChatSessionUser();
            applySessionUser.setUserId(applyUserId);
            applySessionUser.setContactId(contactId);
            applySessionUser.setSessionId(sessionId);
            applySessionUser.setLastReceiveTime(curDate.getTime());
            applySessionUser.setLastMessage(applyInfo);
            UserInfo contactUser = this.userInfoMapper.selectByUserId(contactId);
            applySessionUser.setContactName(contactUser.getNickName());
            chatSessionUserList.add(applySessionUser);

            ChatSessionUser contactSessionUser = new ChatSessionUser();
            contactSessionUser.setUserId(contactId);
            contactSessionUser.setContactId(applyUserId);
            contactSessionUser.setSessionId(sessionId);
            contactSessionUser.setLastReceiveTime(curDate.getTime());
            contactSessionUser.setLastMessage(applyInfo);
            UserInfo applyUserInfo = this.userInfoMapper.selectByUserId(applyUserId);
            contactSessionUser.setContactName(applyUserInfo.getNickName());
            chatSessionUserList.add(contactSessionUser);
            this.chatSessionUserMapper.insertOrUpdateBatch(chatSessionUserList);

            ChatMessage chatMessage = new ChatMessage();
            chatMessage.setSessionId(sessionId);
            chatMessage.setMessageType(MessageTypeEnum.ADD_FRIEND.getType());
            chatMessage.setMessageContent(applyInfo);
            chatMessage.setSendUserId(applyUserId);
            chatMessage.setSendUserNickName(applyUserInfo.getNickName());
            chatMessage.setSendTime(curDate.getTime());
            chatMessage.setContactId(contactId);
            chatMessage.setContactType(UserContactTypeEnum.USER.getType());
            chatMessage.setStatus(MessageStatusEnum.SENDED.getStatus());
            chatMessageMapper.insert(chatMessage);

            MessageSendDto messageSendDto = CopyTools.copy(chatMessage,MessageSendDto.class);
            messageHandler.sendMessage(messageSendDto);

            messageSendDto.setMessageType(MessageTypeEnum.ADD_FRIEND_SELF.getType());
            messageSendDto.setContactId(applyUserId);
            messageSendDto.setExtendData(contactUser);
            messageHandler.sendMessage(messageSendDto);

        }else{
            ChatSessionUser chatSessionUser = new ChatSessionUser();
            chatSessionUser.setUserId(applyUserId);
            chatSessionUser.setContactId(contactId);
            GroupInfo groupInfo = this.groupInfoMapper.selectByGroupId(contactId);
            chatSessionUser.setContactName(groupInfo.getGroupName());
            chatSessionUser.setSessionId(sessionId);
            this.chatSessionUserMapper.insertOrUpdate(chatSessionUser);

            redisComponent.addUserContact(applyUserId,groupInfo.getGroupId());

            channelContextUtils.addUser2Group(applyUserId,groupInfo.getGroupId());
            UserInfo applyUserInfo = this.userInfoMapper.selectByUserId(applyUserId);
            String sendMessage = String.format(MessageTypeEnum.ADD_GROUP.getInitMessage(),applyUserInfo.getNickName());

            ChatSession chatSession = new ChatSession();
            chatSession.setSessionId(sessionId);
            chatSession.setLastReceiveTime(curDate.getTime());
            chatSession.setLastMessage(sendMessage);
            this.chatSessionMapper.insertOrUpdate(chatSession);

            ChatMessage chatMessage = new ChatMessage();
            chatMessage.setSessionId(sessionId);
            chatMessage.setMessageType(MessageTypeEnum.ADD_GROUP.getType());
            chatMessage.setMessageContent(sendMessage);
            chatMessage.setSendUserId(null);
            chatMessage.setSendUserNickName(null);
            chatMessage.setSendTime(curDate.getTime());
            chatMessage.setContactId(contactId);
            chatMessage.setContactType(UserContactTypeEnum.GROUP.getType());
            chatMessage.setStatus(MessageStatusEnum.SENDED.getStatus());
            chatMessageMapper.insert(chatMessage);

            MessageSendDto messageSend = CopyTools.copy(chatMessage,MessageSendDto.class);
            messageSend.setContactId(groupInfo.getGroupId());

            UserContactQuery userContactQuery = new UserContactQuery();
            userContactQuery.setContactId(contactId);
            userContactQuery.setStatus(UserContactStatusEnum.FRIEND.getStatus());
            Integer memberCount = this.userContactMapper.selectCount(userContactQuery);
            messageSend.setMemberCount(memberCount);
            messageSend.setContactName(groupInfo.getGroupName());
            messageHandler.sendMessage(messageSend);
        }
    }
    @Override
    public void removeUserContact(String userId,String contactId,UserContactStatusEnum statusEnum){
        UserContact userContact  = new UserContact();
        userContact.setStatus(statusEnum.getStatus());
        userContactMapper.updateByUserIdAndContactId(userContact,userId,contactId);

        UserContact friendContact = new UserContact();
        if(UserContactStatusEnum.DEL ==statusEnum){
            friendContact.setStatus(UserContactStatusEnum.DEL_BE.getStatus());
        }else if(UserContactStatusEnum.BLACKLIST == statusEnum){
            friendContact.setStatus(UserContactStatusEnum.BLACKLIST_BE.getStatus());
        }
        userContactMapper.updateByUserIdAndContactId(friendContact,userId,contactId);
        redisComponent.removeUserContact(contactId,userId);
        redisComponent.removeUserContact(userId,contactId);
    }

    @Override
    public void removeGroupContact(String userId,String groupId,String contactId,UserContactStatusEnum statusEnum){
        GroupInfo groupInfo = groupInfoMapper.selectByGroupId(groupId);
        if(null==groupInfo||!groupInfo.getGroupOwnerId().equals(userId)){
            throw new BusinessException(ResponseCodeEnum.CODE_600);
        }
        UserContact userContact = new UserContact();
        userContact.setStatus(statusEnum.getStatus());
        userContactMapper.updateByUserIdAndContactId(userContact,contactId,groupId);
        redisComponent.removeUserContact(contactId,groupId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void addContact4Robot(String userId){
           Date curDate = new Date();

           SysSettingDto sysSettingDto = redisComponent.getSysSetting();
           String contactId = sysSettingDto.getRobotUid();
           String contactName = sysSettingDto.getRobotNickName();
           String senMessage = sysSettingDto.getRobotWelcome();
           senMessage = StringTools.cleanHtmlTag(senMessage);

           UserContact userContact = new UserContact();
           userContact.setUserId(userId);
           userContact.setContactId(contactId);
           userContact.setContactType(UserContactTypeEnum.USER.getType());
           userContact.setCreateTime(curDate);
           userContact.setStatus(UserContactStatusEnum.FRIEND.getStatus());
           userContact.setLastUpdateTime(curDate);
           userContactMapper.insert(userContact);

           String sessionId = StringTools.getChatSessionId4User(new String[]{userId,contactId});
           ChatSession chatSession = new ChatSession();
           chatSession.setLastMessage(senMessage);
           chatSession.setSessionId(sessionId);
           chatSession.setLastReceiveTime(curDate.getTime());
           this.chatSessionMapper.insert(chatSession);

           ChatSessionUser applySessionUser = new ChatSessionUser();
           applySessionUser.setUserId(userId);
           applySessionUser.setContactId(contactId);
           applySessionUser.setContactName(contactName);
           applySessionUser.setSessionId(sessionId);
           this.chatSessionUserMapper.insertOrUpdate(applySessionUser);

           ChatMessage chatMessage = new ChatMessage();
           chatMessage.setSessionId(sessionId);
           chatMessage.setMessageType(MessageTypeEnum.CHAT.getType());
           chatMessage.setMessageContent(senMessage);
           chatMessage.setSendUserId(contactId);
           chatMessage.setSendUserNickName(contactName);
           chatMessage.setSendTime(curDate.getTime());
           chatMessage.setContactId(userId);
           chatMessage.setContactType(UserContactTypeEnum.USER.getType());
           chatMessage.setStatus(MessageStatusEnum.SENDED.getStatus());
           chatMessageMapper.insert(chatMessage);

    }


}
