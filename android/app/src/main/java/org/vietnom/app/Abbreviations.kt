package org.vietnom.app

import java.util.Locale

data class Expanded(val text: String, val starts: IntArray, val ends: IntArray)

object Abbreviations {
    private val vi = Locale("vi")
    private fun parse(data: String) = buildMap<String, String> {
        data.trim().split(';','\n').filter { it.isNotBlank() }.forEach { rule ->
            val (keys, value) = rule.trim().split('=', limit = 2)
            keys.split('|').forEach { put(it, value) }
        }
    }
    private val rules = parse("""
ko|k|kh|khg|k0|hk|hok|hông|hổng|khum|khom|hem|khoong|kông=không;đc|dc|đượk=được
ng|ngừi=người;ngta|nta|ng ta=người ta;mn|mng|m.n|mnguoi=mọi người
mik|mk|mjk|mìn=mình;bn=bạn;ny|ngiu|nyêu=người yêu;nyc=người yêu cũ;ck=chồng;vk=vợ
vs=với;cx|cũg|cug=cũng;v|z|zậy|zay|vại=vậy;r|rùi|ròi=rồi;j|jì=gì;ntn=như thế nào
lm=làm;lsao|ls=làm sao;bít|bik|bt=biết;chx=chưa;thui|thoy=thôi;lun=luôn;ak|ạk=ạ
nhiu=nhiều;bnhiu|bnhiêu=bao nhiêu;hqua|hqa=hôm qua;hnay|hn=hôm nay;ngmai=ngày mai
bh|bjo|bgio|bgiờ|bg=bây giờ;baoh=bao giờ;trc=trước;tg|tgian=thời gian;đg|đag=đang
đt|đthoại=điện thoại;đchỉ=địa chỉ;đki|đkí=đăng ký;nt=nhắn tin;tn=tin nhắn
ib|inb=nhắn tin riêng;rep|trl|tlời=trả lời;cmt|bl=bình luận;ad=quản trị viên
tks|thx|camon=cảm ơn;xl=xin lỗi;sn=sinh nhật;cmsn=chúc mừng sinh nhật;hp=hạnh phúc
bth|btg|bthg=bình thường;qtr|qtrọng=quan trọng;vd|v.d=ví dụ;v.v|vv=vân vân
tp.hcm|tp. hcm|tp hcm|tphcm|tp.hồ chí minh=Thành phố Hồ Chí Minh;hcm=Hồ Chí Minh
tp.hn|tp. hn|tphn=Thành phố Hà Nội;tp=thành phố;vn|v.n=Việt Nam
chxhcnvn=Cộng hòa xã hội chủ nghĩa Việt Nam;ubnd=Ủy ban nhân dân;hđnd=Hội đồng nhân dân
đcsvn=Đảng Cộng sản Việt Nam;xhcn=xã hội chủ nghĩa;cnxh=chủ nghĩa xã hội
cccd=căn cước công dân;cmnd=chứng minh nhân dân;bhxh=bảo hiểm xã hội;bhyt=bảo hiểm y tế
bhtn=bảo hiểm thất nghiệp;csgt=cảnh sát giao thông;gtvt=giao thông vận tải
pccc=phòng cháy chữa cháy;gplx=giấy phép lái xe;đhqg=đại học quốc gia;đh=đại học
cđ=cao đẳng;thpt=trung học phổ thông;thcs=trung học cơ sở;gdđt|gd&đt=giáo dục và đào tạo
hssv=học sinh sinh viên;hs=học sinh;sv=sinh viên;gv=giáo viên;sgk=sách giáo khoa
btl=bài tập lớn;ktx=ký túc xá;cntt=công nghệ thông tin;khcn|kh&cn=khoa học và công nghệ
khtn=khoa học tự nhiên;khxh=khoa học xã hội;mxh=mạng xã hội;sđt|sdt=số điện thoại
cty=công ty;tnhh=trách nhiệm hữu hạn;ctcp=công ty cổ phần;dn=doanh nghiệp;bđs=bất động sản
nhnn=ngân hàng nhà nước;vnd|vnđ=đồng Việt Nam;klq=không liên quan;kq=kết quả
kbt|kbiet=không biết;kdc|kđc=không được;đúng k=đúng không
""")
    private val upper = parse("""
HN=Hà Nội;KH=khách hàng;HP=Hải Phòng;ĐK=điều kiện;ĐC=địa chỉ;TS=tiến sĩ;GS=giáo sư
PGS=phó giáo sư;ThS=thạc sĩ;BS=bác sĩ;TH=tiểu học;TW=trung ương;TP=Thành phố
""")
    private val token = Regex("""(?:https?://|www\.)\S+|[\w.+-]+@[\w.-]+|[@#][\p{L}\d_]+|(?<![\p{L}\p{M}\d_])(""" +
        (rules.keys + upper.keys).sortedByDescending { it.length }.joinToString("|") { Regex.escape(it) } +
        """)(?![\p{L}\p{M}\d_])""", RegexOption.IGNORE_CASE)

    fun expand(input: String, enabled: Boolean): Expanded {
        val out = StringBuilder()
        val starts = mutableListOf<Int>()
        val ends = mutableListOf<Int>()
        var pos = 0
        fun copy(until: Int) {
            while (pos < until) {
                out.append(input[pos])
                starts.add(pos)
                pos++
                ends.add(pos)
            }
        }
        if (enabled) for (match in token.findAll(input)) {
            val raw = match.groups[1]?.value ?: continue
            val replacement = upper[raw] ?: rules[raw.lowercase(vi)] ?: continue
            copy(match.range.first)
            out.append(replacement)
            repeat(replacement.length) {
                starts.add(match.range.first)
                ends.add(match.range.last + 1)
            }
            pos = match.range.last + 1
        }
        copy(input.length)
        return Expanded(out.toString(), starts.toIntArray(), ends.toIntArray())
    }
}
