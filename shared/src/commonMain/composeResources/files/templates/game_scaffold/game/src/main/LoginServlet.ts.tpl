import GRoot = fgui.GRoot;
import ILogin = gameLib.ILogin;
import Player = gameLib.Player;
import HTTPUtils = tsCore.HTTPUtils;
import Urls = gameLib.Urls;
import HttpCode = gameLib.HttpCode;
import MessageTip = tsCore.MessageTip;
import StateCode = gameLib.StateCode;
import AppManager = gameLib.AppManager;
import LibStr = gameLib.LibStr;
import GameData = game.GameData;

export class LoginServlet implements ILogin {

    loginToken(callback: ParamHandler) {
        if (!Player.inst.urlParam.isJumpPage())
            GRoot.inst.showModalWait("login...")
        HTTPUtils.create()
            .setUrl(Player.inst.data.getWapUrl(Urls.URL_USER_INFO))
            .setData({token: Player.inst.token})
            .onComplete((data) => {
                if (!Player.inst.urlParam.isJumpPage())
                    GRoot.inst.closeModalWait()
                if (data?.code == HttpCode.OK) {
                    let userData = data.data
                    Player.inst.nickname = userData.nickname
                    Player.inst.money = userData.balance
                    if (userData.avatar?.endsWithAnyIgnore("png", "jpg", "jpeg")) {
                        Player.inst.icon = userData.avatar
                    }
                    Player.inst.mobile = userData.mobile
                    Player.inst.userId = userData.userId
                    Player.inst.coins = userData.coins

                    const myData = Player.inst.data as GameData
                    myData.isFirstNick = userData.isFirstNick
                    myData.isFirstLogin = userData.isFirstLogin
                    myData.firstDepositActivity = userData.first_deposit_activity
                    myData.wedDeposit = userData.wed_deposit
                    if (Player.inst.userId < 0) {
                        MessageTip.showTip(StateCode.getInfo(201))
                        runFun(callback, {code: -1})
                        return
                    }
                    AppManager.onProfileSignIn("mania", Player.inst.userId + "")
                    runFun(callback, data)
                } else {
                    runFun(callback, data)
                }
            })
            .onError((data) => {
                MessageTip.showTip(LibStr.NET_ERROR)
                if (!Player.inst.urlParam.isJumpPage()) GRoot.inst.closeModalWait()
                runFun(callback, {code: -1})
            }).call()
    }

}
