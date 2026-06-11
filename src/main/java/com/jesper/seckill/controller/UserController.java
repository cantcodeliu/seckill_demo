package com.jesper.seckill.controller;

import com.jesper.seckill.entity.User;
import com.jesper.seckill.result.Result;
import com.jesper.seckill.vo.UserVo;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Created by jiangyunxiong on 2018/5/23.
 */
@Controller
@RequestMapping("/user")
public class UserController {

    @RequestMapping("/info")
    @ResponseBody
    public Result<UserVo> info(Model model, User user) {
        return Result.success(UserVo.fromEntity(user));
    }
}
