package com.jesper.seckill.vo;

import com.jesper.seckill.entity.User;

/**
 * 用户前端展示对象。
 */
public class UserVo {
    private Long id;
    private String nickname;
    private String head;

    public static UserVo fromEntity(User user) {
        if (user == null) {
            return null;
        }
        UserVo vo = new UserVo();
        vo.setId(user.getId());
        vo.setNickname(user.getNickname());
        vo.setHead(user.getHead());
        return vo;
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getNickname() {
        return nickname;
    }

    public void setNickname(String nickname) {
        this.nickname = nickname;
    }

    public String getHead() {
        return head;
    }

    public void setHead(String head) {
        this.head = head;
    }
}
